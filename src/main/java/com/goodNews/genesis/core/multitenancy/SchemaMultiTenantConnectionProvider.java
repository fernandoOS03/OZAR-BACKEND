package com.goodNews.genesis.core.multitenancy;

import lombok.extern.slf4j.Slf4j;
import org.hibernate.engine.jdbc.connections.spi.MultiTenantConnectionProvider;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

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
        log.debug("[MultiTenancy] Setting JDBC connection schema to: {}", safeTenant);
        connection.createStatement().execute("SET SCHEMA '" + safeTenant + "'");
        return connection;
    }

    @Override
    public void releaseConnection(String tenantIdentifier, Connection connection) throws SQLException {
        try {
            if (connection != null && !connection.isClosed()) {
                connection.createStatement().execute("SET SCHEMA '" + TenantContext.DEFAULT_TENANT + "'");
            }
        } catch (Exception ignored) {
            // Ignorar para evitar enmascarar errores SQL originales si la transacción fue abortada
        } finally {
            if (connection != null) {
                connection.close();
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
