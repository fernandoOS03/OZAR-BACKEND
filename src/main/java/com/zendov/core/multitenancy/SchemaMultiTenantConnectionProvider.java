package com.zendov.core.multitenancy;

import com.zaxxer.hikari.HikariDataSource;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.engine.jdbc.connections.spi.MultiTenantConnectionProvider;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.regex.Pattern;

/**
 * Proveedor de conexiones multi-tenant por esquemas (TENANT-02, TENANT-07, TENANT-08, M-02).
 * Configura 'SET search_path TO "<safeTenant>", public;' al adquirir y 'SET search_path TO public' al liberar,
 * evictando o abortando físicamente la conexión ante cualquier fallo de reset para evitar contaminación
 * del pool de conexiones HikariCP.
 */
@Slf4j
@Component
public class SchemaMultiTenantConnectionProvider implements MultiTenantConnectionProvider<String> {

    private static final Pattern TENANT_PATTERN = Pattern.compile("^[a-z0-9_]{1,63}$");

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
            try {
                if (!connection.isClosed()) {
                    connection.close();
                }
            } catch (SQLException e) {
                log.warn("[MultiTenancy] Error cerrando any connection: {}", e.getMessage());
            }
        }
    }

    @Override
    public Connection getConnection(String tenantIdentifier) throws SQLException {
        String safeTenant = (tenantIdentifier != null && !tenantIdentifier.isBlank())
                ? tenantIdentifier.trim().toLowerCase()
                : TenantContext.DEFAULT_TENANT;

        if (!TENANT_PATTERN.matcher(safeTenant).matches()) {
            throw new IllegalArgumentException("Identificador de esquema tenant inválido: " + safeTenant);
        }

        Connection connection = dataSource.getConnection();
        try {
            if (connection.getAutoCommit()) {
                connection.setAutoCommit(false);
            }

            try (Statement statement = connection.createStatement()) {
                if (!TenantContext.DEFAULT_TENANT.equalsIgnoreCase(safeTenant)) {
                    statement.execute("SET search_path TO \"" + safeTenant + "\", public");
                } else {
                    statement.execute("SET search_path TO public");
                }
            }
            return connection;
        } catch (SQLException | RuntimeException e) {
            // Camino de error: el SET pudo ejecutarse dentro de una transacción sin confirmar. Se revierte
            // (best-effort), se descarta la conexión del pool y se cierra siempre.
            try {
                if (!connection.isClosed() && !connection.getAutoCommit()) {
                    connection.rollback();
                }
            } catch (SQLException | RuntimeException rollbackEx) {
                e.addSuppressed(rollbackEx);
            }
            evictOrAbortConnection(connection);
            try {
                if (!connection.isClosed()) {
                    connection.close();
                }
            } catch (SQLException | RuntimeException closeEx) {
                e.addSuppressed(closeEx);
            }
            throw e;
        }
    }

    @Override
    public void releaseConnection(String tenantIdentifier, Connection connection) throws SQLException {
        if (connection == null) {
            return;
        }

        try {
            if (!connection.isClosed()) {
                resetSearchPath(connection);
            }
        } catch (SQLException | RuntimeException e) {
            log.error("[MultiTenancy] No se pudo restablecer search_path; descartando conexión contaminada", e);
            evictOrAbortConnection(connection);
        } finally {
            try {
                if (!connection.isClosed()) {
                    connection.close();
                }
            } catch (SQLException | RuntimeException e) {
                log.warn("[MultiTenancy] Error cerrando conexión JDBC: {}", e.getMessage());
            }
        }
    }

    /**
     * Restablece search_path a public de forma durable (P-02). {@code getConnection} deja autoCommit=false, y en
     * PostgreSQL un SET sin LOCAL dentro de una transacción que luego se revierte (rollback de Hikari al devolver
     * la conexión) se deshace. Por eso, si hay transacción abierta: se descarta cualquier resto con rollback
     * (también limpia una transacción abortada), se ejecuta el SET, se confirma con commit y se restaura
     * autoCommit=true. Con autoCommit=true el SET ya es durable y no se necesita commit.
     */
    private void resetSearchPath(Connection connection) throws SQLException {
        boolean transactional = !connection.getAutoCommit();
        if (transactional) {
            connection.rollback();
        }
        try (Statement statement = connection.createStatement()) {
            statement.execute("SET search_path TO public");
        }
        if (transactional) {
            connection.commit();
            connection.setAutoCommit(true);
        }
    }

    private void evictOrAbortConnection(Connection connection) {
        try {
            if (dataSource instanceof HikariDataSource hikariDs) {
                hikariDs.evictConnection(connection);
                return;
            }
            if (dataSource.isWrapperFor(HikariDataSource.class)) {
                HikariDataSource unwrapped = dataSource.unwrap(HikariDataSource.class);
                unwrapped.evictConnection(connection);
                return;
            }
        } catch (Throwable t) {
            log.warn("[MultiTenancy] No fue posible evictar conexión en HikariDataSource: {}", t.getMessage());
        }

        // Fallback robusto en caso de que el DataSource no sea Hikari o falle el unwrap
        try {
            connection.abort(Runnable::run);
        } catch (Throwable abortEx) {
            log.error("[MultiTenancy] Error al abortar físicamente la conexión: {}", abortEx.getMessage());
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
