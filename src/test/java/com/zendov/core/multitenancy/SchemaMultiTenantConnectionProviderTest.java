package com.zendov.core.multitenancy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import javax.sql.DataSource;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SchemaMultiTenantConnectionProviderTest {

    private DataSource dataSource;
    private SchemaMultiTenantConnectionProvider provider;
    private Map<Connection, List<String>> executedStatementsPerConnection;
    private Map<Connection, AtomicBoolean> closedConnections;

    @BeforeEach
    void setUp() {
        TenantContext.clear();
        executedStatementsPerConnection = new ConcurrentHashMap<>();
        closedConnections = new ConcurrentHashMap<>();

        dataSource = (DataSource) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] { DataSource.class },
                (proxy, method, args) -> {
                    if ("getConnection".equals(method.getName())) {
                        return createFakeConnection();
                    }
                    return null;
                });

        provider = new SchemaMultiTenantConnectionProvider(dataSource);
    }

    private Connection createFakeConnection() {
        AtomicBoolean autoCommit = new AtomicBoolean(true);
        AtomicBoolean isClosed = new AtomicBoolean(false);
        List<String> statements = new CopyOnWriteArrayList<>();

        Statement stmt = (Statement) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] { Statement.class },
                (p, m, args) -> {
                    if ("execute".equals(m.getName()) && args != null && args.length > 0) {
                        statements.add((String) args[0]);
                        return true;
                    }
                    return null;
                });

        Connection[] connHolder = new Connection[1];
        connHolder[0] = (Connection) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] { Connection.class },
                (p, m, args) -> {
                    switch (m.getName()) {
                        case "getAutoCommit" -> {
                            return autoCommit.get();
                        }
                        case "setAutoCommit" -> {
                            autoCommit.set((Boolean) args[0]);
                            return null;
                        }
                        case "isClosed" -> {
                            return isClosed.get();
                        }
                        case "close" -> {
                            isClosed.set(true);
                            return null;
                        }
                        case "createStatement" -> {
                            return stmt;
                        }
                        case "rollback" -> {
                            return null;
                        }
                        case "equals" -> {
                            return p == args[0];
                        }
                        case "hashCode" -> {
                            return System.identityHashCode(p);
                        }
                        default -> {
                            return null;
                        }
                    }
                });

        executedStatementsPerConnection.put(connHolder[0], statements);
        closedConnections.put(connHolder[0], isClosed);
        return connHolder[0];
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("20 hilos concurrentes alternando public, evt_alpha y evt_beta restableciendo search_path a public en release")
    void testConcurrentExecutionWith20Threads() throws InterruptedException {
        int threadCount = 20;
        String[] tenants = { "public", "evt_alpha", "evt_beta" };

        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);

        List<Throwable> errors = new CopyOnWriteArrayList<>();
        Map<Integer, String> threadObservedTenant = new ConcurrentHashMap<>();
        Map<Integer, List<String>> threadStatements = new ConcurrentHashMap<>();

        for (int i = 0; i < threadCount; i++) {
            final int index = i;
            final String assignedTenant = tenants[index % tenants.length];

            executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();

                    TenantContext.setCurrentTenant(assignedTenant);
                    threadObservedTenant.put(index, TenantContext.getCurrentTenant());

                    Connection conn = provider.getConnection(assignedTenant);
                    threadStatements.put(index, executedStatementsPerConnection.get(conn));

                    provider.releaseConnection(assignedTenant, conn);

                    TenantContext.clear();
                } catch (Throwable t) {
                    errors.add(t);
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        assertTrue(readyLatch.await(5, TimeUnit.SECONDS), "Los hilos no estuvieron listos a tiempo");
        startLatch.countDown();
        assertTrue(doneLatch.await(5, TimeUnit.SECONDS), "Los hilos no terminaron a tiempo");
        executor.shutdown();

        assertTrue(errors.isEmpty(), "Ocurrieron errores en la ejecución concurrente: " + errors);

        for (int i = 0; i < threadCount; i++) {
            String assignedTenant = tenants[i % tenants.length];
            assertEquals(assignedTenant, threadObservedTenant.get(i),
                    "El tenant observado en el hilo " + i + " no coincide");

            List<String> stmts = threadStatements.get(i);
            assertNotNull(stmts, "No se registraron sentencias para el hilo " + i);

            // M-02: Cada conexión ejecuta SET search_path al adquirir y SET search_path TO public al liberar (total: 2)
            assertEquals(2, stmts.size(),
                    "Debe ejecutarse 1 SET al adquirir y 1 SET de restablecimiento a public al liberar para " + assignedTenant);

            if ("public".equals(assignedTenant)) {
                assertEquals("SET search_path TO public", stmts.get(0));
            } else {
                assertEquals("SET search_path TO \"" + assignedTenant + "\", public", stmts.get(0));
            }
            assertEquals("SET search_path TO public", stmts.get(1),
                    "Al liberar, siempre debe restablecer search_path a public");
        }

        closedConnections.forEach(
                (conn, isClosed) -> assertTrue(isClosed.get(), "Todas las conexiones deben cerrarse al ser liberadas"));
        assertNull(TenantContext.getCurrentTenant(), "TenantContext no debe tener fugas al finalizar");
    }

    @Test
    @DisplayName("Validación estricta de regex para prevención de inyección SQL")
    void testTenantIdentifierRegexValidation() {
        assertDoesNotThrow(() -> provider.releaseConnection("evt_valid", provider.getConnection("evt_valid")));
        assertDoesNotThrow(() -> provider.releaseConnection("evt_123_test", provider.getConnection("evt_123_test")));
        assertDoesNotThrow(() -> provider.releaseConnection("public", provider.getConnection("public")));
        assertDoesNotThrow(() -> provider.releaseConnection(null, provider.getConnection(null)));
        assertDoesNotThrow(() -> provider.releaseConnection("", provider.getConnection("   ")));

        assertThrows(IllegalArgumentException.class, () -> provider.getConnection("evt_alpha; DROP TABLE users;--"));
        assertThrows(IllegalArgumentException.class, () -> provider.getConnection("evt-with-hyphen"));
        assertThrows(IllegalArgumentException.class, () -> provider.getConnection("evt\"quote"));
        assertThrows(IllegalArgumentException.class, () -> provider.getConnection("evt space"));
        assertThrows(IllegalArgumentException.class, () -> provider.getConnection("evt$injection"));
    }

    @Test
    @DisplayName("TenantRunner restaura fielmente el contexto padre en llamadas anidadas y excepciones")
    void testTenantRunnerNestedContext() {
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        TransactionStatus txStatus = mock(TransactionStatus.class);
        when(txManager.getTransaction(any())).thenReturn(txStatus);

        TenantMigrationService migrationService = mock(TenantMigrationService.class);
        TenantRunner runner = new TenantRunner(txManager, migrationService);

        assertNull(TenantContext.getCurrentTenant());

        String result = runner.runInTenantContext("evt_alpha", () -> {
            assertEquals("evt_alpha", TenantContext.getCurrentTenant());

            String nestedResult = runner.runInTenantContext("evt_beta", () -> {
                assertEquals("evt_beta", TenantContext.getCurrentTenant());
                return "nested_ok";
            });

            assertEquals("nested_ok", nestedResult);
            assertEquals("evt_alpha", TenantContext.getCurrentTenant(), "Debe restaurar evt_alpha tras inner");

            assertThrows(RuntimeException.class, () -> runner.runInTenantContext("evt_gamma", () -> {
                assertEquals("evt_gamma", TenantContext.getCurrentTenant());
                throw new RuntimeException("Fallo intencional");
            }));

            assertEquals("evt_alpha", TenantContext.getCurrentTenant(),
                    "Debe restaurar evt_alpha tras excepción en inner");
            return "outer_ok";
        });

        assertEquals("outer_ok", result);
        assertNull(TenantContext.getCurrentTenant(),
                "TenantContext debe quedar en null tras finalizar el contexto externo");
    }

    @Test
    @DisplayName("TenantRunner en 20 hilos concurrentes mantiene aislamiento total de ThreadLocal")
    void testTenantRunnerConcurrentIsolation() throws InterruptedException {
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        TransactionStatus txStatus = mock(TransactionStatus.class);
        when(txManager.getTransaction(any())).thenReturn(txStatus);

        TenantMigrationService migrationService = mock(TenantMigrationService.class);
        TenantRunner runner = new TenantRunner(txManager, migrationService);

        int threadCount = 20;
        String[] tenants = { "public", "evt_alpha", "evt_beta" };
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch latch = new CountDownLatch(threadCount);
        AtomicInteger successCount = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            final String tenant = tenants[i % tenants.length];
            executor.submit(() -> {
                try {
                    runner.runInTenantContext(tenant, () -> {
                        assertEquals(tenant, TenantContext.getCurrentTenant());
                        return null;
                    });
                    assertNull(TenantContext.getCurrentTenant(), "El ThreadLocal debe estar limpio al salir");
                    successCount.incrementAndGet();
                } finally {
                    latch.countDown();
                }
            });
        }

        assertTrue(latch.await(5, TimeUnit.SECONDS));
        executor.shutdown();
        assertEquals(threadCount, successCount.get(), "Todos los 20 hilos debieron mantener aislamiento perfecto");
    }
}
