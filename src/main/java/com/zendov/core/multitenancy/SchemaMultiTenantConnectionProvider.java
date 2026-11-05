package com.zendov.core.multitenancy;

import lombok.extern.slf4j.Slf4j;
import org.hibernate.engine.jdbc.connections.spi.MultiTenantConnectionProvider;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.regex.Pattern;

/**
 * Proveedor de conexiones multi-tenant por esquemas (TENANT-02, TENANT-07, TENANT-08).
 * Configura 'SET search_path TO "<safeTenant>", public;' al adquirir y 'RESET search_path;' al liberar,
 * abortando físicamente la conexión ante cualquier fallo de rollback o reset para evitar contaminación
 * del pool de conexiones HikariCP.
 */
@Slf4j
@Component
public class SchemaMultiTenantConnectionProvider implements MultiTenantConnectionProvider<String> {

    private static final Pattern TENANT_PATTERN = Pattern.compile("^[a-zA-Z0-9_]+$");

    private final DataSource dataSource;

    public SchemaMultiTenantConnectionProvider(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public Connection getAnyConnection() throws SQLException {
        return dataSource.getConnection();
    }

    @Override
    public void releaseAnyConnection(Connection connection) throws SQLException {
        if (connection != null) {
            connection.close();
        }
    }

    @Override
    public Connection getConnection(String tenantIdentifier) throws SQLException {
        String safeTenant = (tenantIdentifier != null && !tenantIdentifier.isBlank())
                ? tenantIdentifier.trim()
                : TenantContext.DEFAULT_TENANT;

        if (!TENANT_PATTERN.matcher(safeTenant).matches()) {
            throw new IllegalArgumentException("Identificador de esquema tenant inválido: " + safeTenant);
        }

        Connection connection = dataSource.getConnection();
        try {
            if (connection.getAutoCommit()) {
                connection.setAutoCommit(false);
            }

            if (!TenantContext.DEFAULT_TENANT.equalsIgnoreCase(safeTenant)) {
                try (Statement statement = connection.createStatement()) {
                    statement.execute("SET search_path TO \"" + safeTenant + "\", public");
                }
            }
            return connection;
        } catch (SQLException | RuntimeException e) {
            try {
                connection.close();
            } catch (SQLException closeEx) {
                e.addSuppressed(closeEx);
            }
            throw e;
        }
    }

    @Override
    public void releaseConnection(String tenantIdentifier, Connection connection) throws SQLException {
        if (connection != null) {
            boolean errorOccurred = false;
            try {
                if (!connection.isClosed()) {
                    if (!connection.getAutoCommit()) {
                        connection.rollback();
                    }
                    if (tenantIdentifier != null && !tenantIdentifier.isBlank()
                            && !TenantContext.DEFAULT_TENANT.equalsIgnoreCase(tenantIdentifier.trim())) {
                        try (Statement statement = connection.createStatement()) {
                            statement.execute("RESET search_path;");
                        }
                    }
                }
            } catch (SQLException e) {
                errorOccurred = true;
                log.warn("[MultiTenancy] Error durante rollback o RESET search_path al liberar conexión: {}", e.getMessage());
                try {
                    connection.abort(Runnable::run);
                } catch (Throwable abortEx) {
                    log.error("[MultiTenancy] Error al abortar/evictar conexión JDBC física: {}", abortEx.getMessage());
                    try {
                        if (dataSource instanceof com.zaxxer.hikari.HikariDataSource hikariDs) {
                            if (hikariDs.getHikariPoolMXBean() != null) {
                                hikariDs.getHikariPoolMXBean().softEvictConnections();
                            }
                        }
                    } catch (Throwable t) {
                        log.error("[MultiTenancy] Error al soft-evictar conexiones en Hikari: {}", t.getMessage());
                    }
                }
            } finally {
                if (!errorOccurred) {
                    try {
                        if (!connection.isClosed()) {
                            connection.close();
                        }
                    } catch (SQLException e) {
                        log.error("[MultiTenancy] Error al cerrar conexión JDBC: {}", e.getMessage());
                    }
                }
            }
        }
    }

    @Override
    public boolean supportsAggressiveRelease() {
        return false;
    }

    @Override
    public boolean isUnwrappableAs(Class<?> unwrapType) {
        return false;
    }

    @Override
    public <T> T unwrap(Class<T> unwrapType) {
        return null;
    }
}
