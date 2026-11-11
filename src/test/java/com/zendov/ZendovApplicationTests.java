package com.zendov;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.Statement;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.TestPropertySource;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.flyway.enabled=false",
        "multitenancy.migrate-all-on-startup=false",
        "spring.datasource.url=jdbc:postgresql://localhost:5432/dummy",
        "spring.datasource.username=dummy",
        "spring.datasource.password=dummy",
        "aws_region=us-east-1",
        "aws_access_key_id=dummy",
        "aws_secret_access_key=dummy",
        "aws.ses.sender-email=test@example.com",
        "cloudflare.r2.bucket-name=dummy",
        "cloudflare.r2.account-id=dummy",
        "cloudflare.r2.access-key=dummy",
        "cloudflare.r2.secret-key=dummy",
        "cloudflare.r2.endpoint=https://dummy.r2.cloudflarestorage.com",
        "cloudflare.r2.public-url=https://dummy.r2.dev",
        "frontend.url.registro.viaje=https://dummy.com",
        "jwt.secret.key=MTIzNDU2Nzg5MDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIzNDU2Nzg5MDEyMzQ1Njc4",
        "cors.allowed-origins=http://localhost:5173",
        "registration-token.secret=mySecretKeyForTestingPurposesThatIsLongEnough1234567890"
})
class ZendovApplicationTests {

    @TestConfiguration
    static class TestDataSourceConfig {
        @Bean
        @Primary
        public DataSource dataSource() throws Exception {
            DataSource ds = mock(DataSource.class);
            Connection conn = mock(Connection.class);
            DatabaseMetaData meta = mock(DatabaseMetaData.class);
            Statement stmt = mock(Statement.class);

            when(conn.getMetaData()).thenReturn(meta);
            when(meta.getDatabaseProductName()).thenReturn("PostgreSQL");
            when(meta.getDatabaseMajorVersion()).thenReturn(15);
            when(meta.getDatabaseMinorVersion()).thenReturn(0);
            when(meta.getDatabaseProductVersion()).thenReturn("15.0");
            when(meta.getDriverName()).thenReturn("PostgreSQL JDBC Driver");
            when(meta.getDriverVersion()).thenReturn("42.7.2");
            when(conn.createStatement()).thenReturn(stmt);
            when(conn.getAutoCommit()).thenReturn(true);
            when(ds.getConnection()).thenReturn(conn);
            when(ds.getConnection(any(), any())).thenReturn(conn);
            return ds;
        }
    }

    @Test
    void contextLoads() {
    }

}
