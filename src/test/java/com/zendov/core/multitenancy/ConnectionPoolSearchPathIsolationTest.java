package com.zendov.core.multitenancy;

import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.formularios.repositories.FormularioCampoRepository;
import com.zendov.modulos.reportes.dtos.DashboardResponse;
import com.zendov.modulos.reportes.services.ReportesService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import javax.sql.DataSource;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Suite de Pruebas de Aislamiento de Pool de Conexiones HikariCP y search_path (TENANT-02, TENANT-07, TENANT-08, M-02).
 * Verifica que tras consultar el dashboard de un tenant (evt_a) en ReportesService:
 * 1. La conexión devuelta al pool restablece search_path a 'public' en releaseConnection.
 * 2. La consulta posterior 'SHOW search_path' devuelva estrictamente 'public' sin contaminación.
 * 3. En caso de error en reset durante releaseConnection, la conexión es evictada o abortada físicamente.
 */
@ExtendWith(MockitoExtension.class)
class ConnectionPoolSearchPathIsolationTest {

    @Mock
    private EventoRepository eventoRepository;

    @Mock
    private FormularioCampoRepository formularioCampoRepository;

    @Mock
    private TenantMigrationService tenantMigrationService;

    @Mock
    private EntityManager entityManager;

    @Mock
    private Query mockQuery;

    private DataSource mockDataSource;
    private SchemaMultiTenantConnectionProvider connectionProvider;
    private TenantRunner tenantRunner;
    private ReportesService reportesService;

    private final UUID eventoAId = UUID.randomUUID();
    private final String tenantA = "evt_a";

    // Simulación del estado interno de search_path en la conexión del pool
    private final AtomicReference<String> simulatedPoolSearchPath = new AtomicReference<>("public");
    private final List<String> sqlExecutionLog = new CopyOnWriteArrayList<>();
    private final AtomicBoolean connectionAborted = new AtomicBoolean(false);
    private final AtomicBoolean connectionClosed = new AtomicBoolean(false);
    // Estado transaccional simulado (P-02): un SET sin commit se pierde cuando el pool hace rollback al cerrar
    private final AtomicBoolean poolAutoCommit = new AtomicBoolean(true);
    private final AtomicReference<String> committedSearchPath = new AtomicReference<>("public");

    private Connection poolPhysicalConnection;

    @BeforeEach
    void setUp() throws SQLException {
        TenantContext.clear();
        sqlExecutionLog.clear();
        simulatedPoolSearchPath.set("public");
        connectionAborted.set(false);
        connectionClosed.set(false);
        poolAutoCommit.set(true);
        committedSearchPath.set("public");

        // 1. Simulación de conexión física de HikariCP con seguimiento real de search_path
        Statement mockStatement = (Statement) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] { Statement.class },
                (proxy, method, args) -> {
                    String methodName = method.getName();
                    if ("execute".equals(methodName) && args != null && args.length > 0) {
                        String sql = (String) args[0];
                        sqlExecutionLog.add(sql);
                        if (sql.startsWith("SET search_path TO")) {
                            simulatedPoolSearchPath.set(sql.replace("SET search_path TO", "").trim());
                            if (poolAutoCommit.get()) {
                                committedSearchPath.set(simulatedPoolSearchPath.get());
                            }
                        } else if (sql.startsWith("RESET search_path")) {
                            simulatedPoolSearchPath.set("public");
                        }
                        return true;
                    }
                    if ("executeQuery".equals(methodName) && args != null && args.length > 0) {
                        String sql = (String) args[0];
                        sqlExecutionLog.add(sql);
                        if (sql.equalsIgnoreCase("SHOW search_path")) {
                            ResultSet rs = mock(ResultSet.class);
                            lenient().when(rs.next()).thenReturn(true, false);
                            lenient().when(rs.getString(1)).thenAnswer(inv -> simulatedPoolSearchPath.get());
                            lenient().when(rs.getString("search_path")).thenAnswer(inv -> simulatedPoolSearchPath.get());
                            return rs;
                        }
                    }
                    return null;
                });

        poolPhysicalConnection = (Connection) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] { Connection.class },
                (proxy, method, args) -> {
                    String methodName = method.getName();
                    switch (methodName) {
                        case "createStatement" -> {
                            return mockStatement;
                        }
                        case "getAutoCommit" -> {
                            return poolAutoCommit.get();
                        }
                        case "setAutoCommit" -> {
                            boolean newAutoCommit = (Boolean) args[0];
                            if (newAutoCommit && !poolAutoCommit.get()) {
                                // JDBC: cambiar a autoCommit=true confirma la transacción en curso
                                committedSearchPath.set(simulatedPoolSearchPath.get());
                            }
                            poolAutoCommit.set(newAutoCommit);
                            return null;
                        }
                        case "commit" -> {
                            committedSearchPath.set(simulatedPoolSearchPath.get());
                            return null;
                        }
                        case "isClosed" -> {
                            return connectionClosed.get();
                        }
                        case "close" -> {
                            // En un pool HikariCP, close() devuelve la conexión al pool y hace rollback
                            // de cualquier transacción pendiente: un SET sin commit se deshace.
                            if (!poolAutoCommit.get()) {
                                simulatedPoolSearchPath.set(committedSearchPath.get());
                            }
                            connectionClosed.set(true);
                            return null;
                        }
                        case "abort" -> {
                            connectionAborted.set(true);
                            connectionClosed.set(true);
                            return null;
                        }
                        case "rollback" -> {
                            simulatedPoolSearchPath.set(committedSearchPath.get());
                            return null;
                        }
                        default -> {
                            return null;
                        }
                    }
                });

        mockDataSource = mock(DataSource.class);
        lenient().when(mockDataSource.getConnection()).thenAnswer(inv -> {
            connectionClosed.set(false);
            poolAutoCommit.set(true); // Hikari restablece autoCommit al valor por defecto al entregar la conexión
            return poolPhysicalConnection;
        });

        // 2. Inicializar SchemaMultiTenantConnectionProvider
        connectionProvider = new SchemaMultiTenantConnectionProvider(mockDataSource);

        // 3. Inicializar PlatformTransactionManager y TenantRunner
        PlatformTransactionManager txManager = new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) throws TransactionException {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) throws TransactionException {
            }

            @Override
            public void rollback(TransactionStatus status) throws TransactionException {
            }
        };

        tenantRunner = new TenantRunner(txManager, tenantMigrationService);

        // 4. Inicializar ReportesService
        reportesService = new ReportesService(eventoRepository, formularioCampoRepository, tenantRunner, tenantMigrationService);
        ReflectionTestUtils.setField(reportesService, "entityManager", entityManager);

        // Configuración de evento A
        EventoEntity eventoA = new EventoEntity();
        eventoA.setId(eventoAId);
        eventoA.setNombre("Evento A");
        eventoA.setTenantId(tenantA);
        eventoA.setActivo(true);
        lenient().when(eventoRepository.findById(eventoAId)).thenReturn(Optional.of(eventoA));

        // Mocks de EntityManager para que agregarResumen() y demás agregaciones de ReportesService no lancen NPE
        lenient().when(entityManager.createQuery(anyString())).thenReturn(mockQuery);
        lenient().when(entityManager.createNativeQuery(anyString())).thenReturn(mockQuery);
        lenient().when(mockQuery.getSingleResult()).thenReturn(0L);
        lenient().when(mockQuery.getResultList()).thenReturn(Collections.emptyList());
        lenient().when(formularioCampoRepository.findAllByOrderByOrdenAsc()).thenReturn(Collections.emptyList());
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("1. Tras consultar el dashboard de evt_a en ReportesService, la conexión devuelta al pool restablece search_path a 'public'")
    void testSearchPathIsResetToPublicAfterDashboardQuery() throws SQLException {
        // Estado inicial de la conexión en el pool antes de la petición
        try (Connection conn = mockDataSource.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SHOW search_path")) {
            assertTrue(rs.next());
            assertEquals("public", rs.getString(1), "El search_path inicial debe ser 'public'");
        }

        // Simular ciclo Hibernate: Adquirir conexión para evt_a vía SchemaMultiTenantConnectionProvider
        Connection tenantConn = connectionProvider.getConnection(tenantA);
        assertNotNull(tenantConn);

        // Durante la ejecución en el tenant, el search_path debe ser evt_a, public
        assertEquals("\"evt_a\", public", simulatedPoolSearchPath.get(),
                "Durante la adquisición del tenant, el search_path debe apuntar a \"evt_a\", public");

        // Act: Ejecutar consulta de dashboard en ReportesService
        DashboardResponse response = reportesService.obtenerDashboard(eventoAId);
        assertNotNull(response, "El dashboard debe calcularse correctamente");

        // Simular liberación de la conexión de vuelta al pool de HikariCP
        connectionProvider.releaseConnection(tenantA, tenantConn);

        // Assert 1: M-02 Comprobar que SE ejecutó 'SET search_path TO public' al liberar
        assertTrue(sqlExecutionLog.contains("SET search_path TO public"),
                "Debe ejecutarse 'SET search_path TO public' al liberar la conexión");
        assertEquals("public", simulatedPoolSearchPath.get(),
                "Tras liberar la conexión, search_path debe haber quedado en 'public'");

        // Assert 2: Al tomar una conexión del pool para default tenant, ejecuta explícitamente SET search_path TO public
        Connection nextConn = connectionProvider.getConnection(TenantContext.DEFAULT_TENANT);
        assertEquals("public", simulatedPoolSearchPath.get(),
                "Al adquirir conexión para DEFAULT_TENANT, el search_path queda explícitamente en 'public'");
        connectionProvider.releaseConnection(TenantContext.DEFAULT_TENANT, nextConn);

        // Assert 3: TenantContext no debe quedar fijado
        assertNull(TenantContext.getCurrentTenant(),
                "TenantContext debe quedar limpio tras salir de ReportesService");
    }

    @Test
    @DisplayName("2. Cierre seguro de conexión al liberar")
    void testConnectionIsClosedOnRelease() throws SQLException {
        Connection testConn = connectionProvider.getConnection(tenantA);
        assertNotNull(testConn);
        connectionProvider.releaseConnection(tenantA, testConn);
        assertTrue(connectionClosed.get(), "La conexión debe quedar cerrada/devuelta al pool");
    }

    @Test
    @DisplayName("3. Adquisición con tenant específico (default) ejecuta explícitamente SET search_path TO public")
    void testDefaultTenantConnectionUsesPublic() throws SQLException {
        Connection defaultConn = connectionProvider.getConnection(TenantContext.DEFAULT_TENANT);
        assertNotNull(defaultConn);

        boolean executedPublicSet = sqlExecutionLog.stream()
                .anyMatch(sql -> sql.equals("SET search_path TO public"));
        assertTrue(executedPublicSet, "Debe ejecutar explícitamente SET search_path TO public para default tenant");

        connectionProvider.releaseConnection(TenantContext.DEFAULT_TENANT, defaultConn);
    }

    @Test
    @DisplayName("4. [M-02] Si falla el restablecimiento de search_path en release, la conexión es abortada/evictada")
    void testReleaseConnectionAbortsOnResetFailure() throws SQLException {
        Connection faultyConn = (Connection) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] { Connection.class },
                (proxy, method, args) -> {
                    String methodName = method.getName();
                    switch (methodName) {
                        case "getAutoCommit" -> {
                            return false;
                        }
                        case "rollback" -> {
                            return null;
                        }
                        case "createStatement" -> {
                            Statement faultyStmt = mock(Statement.class);
                            when(faultyStmt.execute(anyString())).thenThrow(new SQLException("Simulated connection failure on reset"));
                            return faultyStmt;
                        }
                        case "isClosed" -> {
                            return connectionClosed.get();
                        }
                        case "close" -> {
                            connectionClosed.set(true);
                            return null;
                        }
                        case "abort" -> {
                            connectionAborted.set(true);
                            connectionClosed.set(true);
                            return null;
                        }
                        default -> {
                            return null;
                        }
                    }
                });

        assertDoesNotThrow(() -> connectionProvider.releaseConnection(tenantA, faultyConn));
        assertTrue(connectionAborted.get(), "La conexión debe haber sido abortada físicamente ante el fallo en reset");
    }

    @Test
    @DisplayName("5. [P-02] El reset de search_path en release persiste: el rollback del pool al cerrar no lo deshace")
    void testSearchPathResetSurvivesPoolRollbackOnClose() throws SQLException {
        Connection tenantConn = connectionProvider.getConnection(tenantA);
        assertFalse(poolAutoCommit.get(), "getConnection deja autoCommit=false (transacción implícita)");
        assertEquals("\"evt_a\", public", simulatedPoolSearchPath.get());

        connectionProvider.releaseConnection(tenantA, tenantConn);

        assertTrue(connectionClosed.get(), "La conexión debe cerrarse al liberar");
        assertEquals("public", committedSearchPath.get(),
                "El SET search_path TO public debe estar confirmado (commit) antes de cerrar");
        assertEquals("public", simulatedPoolSearchPath.get(),
                "Tras el rollback del pool al cerrar, la conexión debe seguir con search_path=public");
    }
}
