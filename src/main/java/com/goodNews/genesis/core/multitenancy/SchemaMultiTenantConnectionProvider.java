package com.goodNews.genesis.core.multitenancy;

import lombok.extern.slf4j.Slf4j;
import org.hibernate.engine.jdbc.connections.spi.MultiTenantConnectionProvider;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

@Slf4j
@Component
public class SchemaMultiTenantConnectionProvider implements MultiTenantConnectionProvider<String> {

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
        connection.close();
    }

    @Override
    public Connection getConnection(String tenantIdentifier) throws SQLException {
        Connection connection = dataSource.getConnection();
        String safeTenant = (tenantIdentifier != null && !tenantIdentifier.isBlank())
                ? tenantIdentifier : TenantContext.DEFAULT_TENANT;
        log.debug("[MultiTenancy] Setting JDBC connection search_path to: {}, public", safeTenant);
        
        if (connection.getAutoCommit()) {
            connection.setAutoCommit(false);
        }
        try (Statement statement = connection.createStatement()) {
            statement.execute("SET search_path TO \"" + safeTenant + "\", public");
        }
        return connection;
    }

    @Override
    public void releaseConnection(String tenantIdentifier, Connection connection) throws SQLException {
        try {
            if (connection != null && !connection.isClosed()) {
                if (!connection.getAutoCommit()) {
                    try {
                        connection.rollback();
                    } catch (Exception ex) {
                        log.trace("[MultiTenancy] Rollback previo al cierre de conexión: {}", ex.getMessage());
                    }
                }
                try (Statement statement = connection.createStatement()) {
                    statement.execute("SET search_path TO \"" + TenantContext.DEFAULT_TENANT + "\", public");
                }
            }
        } catch (Exception e) {
            log.warn("[MultiTenancy] No se pudo resetear el search_path en releaseConnection: {}", e.getMessage());
        } finally {
            if (connection != null) {
                try {
                    connection.close();
                } catch (Exception e) {
                    log.error("[MultiTenancy] Error al cerrar conexión JDBC: {}", e.getMessage());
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
