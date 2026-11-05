package com.zendov.core.multitenancy;

import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.formularios.entities.FormularioCampoEntity;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Suite de Pruebas de Aislamiento de Pool de Conexiones HikariCP y search_path (TENANT-02, TENANT-07, TENANT-08).
 * Verifica que tras consultar el dashboard de un tenant (evt_a) en ReportesService:
 * 1. La conexión física/lógica devuelta al pool ejecute RESET search_path.
 * 2. La consulta posterior 'SHOW search_path' devuelva estrictamente 'public' sin contaminación.
 * 3. En caso de error en releaseConnection, la conexión es abortada y evictada del pool.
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

    private Connection poolPhysicalConnection;

    @BeforeEach
    void setUp() throws SQLException {
        TenantContext.clear();
        sqlExecutionLog.clear();
        simulatedPoolSearchPath.set("public");
        connectionAborted.set(false);
        connectionClosed.set(false);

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
                            return true;
                        }
                        case "setAutoCommit" -> {
                            return null;
                        }
                        case "isClosed" -> {
                            return connectionClosed.get();
                        }
                        case "close" -> {
                            // En un pool HikariCP, close() devuelve la conexión al pool
                            connectionClosed.set(true);
                            return null;
                        }
                        case "abort" -> {
                            connectionAborted.set(true);
                            connectionClosed.set(true);
                            return null;
                        }
                        case "rollback" -> {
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
        lenient().when(mockQuery.getSingleResult()).thenReturn(0L);
        lenient().when(mockQuery.getResultList()).thenReturn(Collections.emptyList());
        lenient().when(formularioCampoRepository.findAllByOrderByOrdenAsc()).thenReturn(Collections.emptyList());
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("1. Tras consultar el dashboard de evt_a en ReportesService, la conexión devuelta al pool tiene SHOW search_path igual a 'public'")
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

        // Assert 1: Comprobar que se ejecutó 'RESET search_path;'
        assertTrue(sqlExecutionLog.contains("RESET search_path;"),
                "Debe haberse ejecutado 'RESET search_path;' al liberar la conexión");

        // Assert 2: Al tomar una conexión del pool, SHOW search_path es estrictamente 'public'
        try (Connection poolConn = mockDataSource.getConnection();
             Statement stmt = poolConn.createStatement();
             ResultSet rs = stmt.executeQuery("SHOW search_path")) {
            assertTrue(rs.next());
            String activeSearchPath = rs.getString(1);
            assertEquals("public", activeSearchPath,
                    "SHOW search_path de la conexión devuelta al pool debe ser obligatoriamente 'public'");
        }

        // Assert 3: TenantContext no debe quedar fijado
        assertNull(TenantContext.getCurrentTenant(),
                "TenantContext debe quedar limpio tras salir de ReportesService");
    }

    @Test
    @DisplayName("2. Si ocurre un fallo en RESET search_path durante releaseConnection, la conexión es abortada y no regresa sucia al pool")
    void testConnectionIsAbortedOnReleaseFailure() throws SQLException {
        Statement failingStmt = (Statement) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] { Statement.class },
                (proxy, method, args) -> {
                    if ("execute".equals(method.getName()) && args != null && args.length > 0) {
                        String sql = (String) args[0];
                        if (sql.startsWith("RESET search_path")) {
                            throw new SQLException("Simulated RESET search_path failure");
                        }
                    }
                    return true;
                });

        Connection failingConn = (Connection) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] { Connection.class },
                (proxy, method, args) -> {
                    String methodName = method.getName();
                    if ("createStatement".equals(methodName)) {
                        return failingStmt;
                    }
                    if ("getAutoCommit".equals(methodName)) {
                        return true;
                    }
                    if ("isClosed".equals(methodName)) {
                        return connectionClosed.get();
                    }
                    if ("abort".equals(methodName)) {
                        connectionAborted.set(true);
                        return null;
                    }
                    if ("close".equals(methodName)) {
                        connectionClosed.set(true);
                        return null;
                    }
                    return null;
                });

        // Act: Intentar liberar con fallo en RESET
        connectionProvider.releaseConnection(tenantA, failingConn);

        // Assert: La conexión física fue abortada inmediatamente para evitar contaminación
        assertTrue(connectionAborted.get(),
                "Ante fallo en RESET search_path, connection.abort(...) DEBE ser invocado inmediatamente");
    }

    @Test
    @DisplayName("3. Adquisición sin tenant específico (default) utiliza search_path público sin modificarlo")
    void testDefaultTenantConnectionUsesPublic() throws SQLException {
        Connection defaultConn = connectionProvider.getConnection(TenantContext.DEFAULT_TENANT);
        assertNotNull(defaultConn);

        // No debe ejecutar SET search_path para el tenant default
        boolean executedTenantSet = sqlExecutionLog.stream()
                .anyMatch(sql -> sql.startsWith("SET search_path TO \"public\""));
        assertFalse(executedTenantSet, "No debe ejecutar SET search_path redundante para el tenant por defecto");

        connectionProvider.releaseConnection(TenantContext.DEFAULT_TENANT, defaultConn);
    }
}
