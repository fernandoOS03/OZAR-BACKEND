package com.zendov.support;

import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectResponse;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.ses.model.SendEmailRequest;
import software.amazon.awssdk.services.ses.model.SendEmailResponse;
import software.amazon.awssdk.services.ses.model.SendRawEmailRequest;
import software.amazon.awssdk.services.ses.model.SendRawEmailResponse;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

/**
 * Base única para pruebas de integración reales contra PostgreSQL 17 efímero (Testcontainers).
 * Comparte un único contenedor y un único ApplicationContext entre todas las clases derivadas,
 * ejecutando Flyway V1__init_public.sql y V1__init_tenant.sql sin tocar Supabase ni servicios cloud reales.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(AbstractPostgresIntegrationTest.ExternalCloudMocksConfig.class)
public abstract class AbstractPostgresIntegrationTest {

    @SuppressWarnings("resource")
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17-alpine")
                    .withDatabaseName("zendov_test")
                    .withUsername("zendov")
                    .withPassword("zendov_secret");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("multitenancy.migrate-all-on-startup", () -> "true");
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "10");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "2");

        registry.add("aws_region", () -> "us-east-1");
        registry.add("aws_access_key_id", () -> "test-access-key");
        registry.add("aws_secret_access_key", () -> "test-secret-key");
        registry.add("aws.ses.sender-email", () -> "no-reply@zendov.test");

        registry.add("cloudflare.r2.bucket-name", () -> "zendov-test-bucket");
        registry.add("cloudflare.r2.account-id", () -> "test-account");
        registry.add("cloudflare.r2.access-key", () -> "test-r2-key");
        registry.add("cloudflare.r2.secret-key", () -> "test-r2-secret");
        registry.add("cloudflare.r2.endpoint", () -> "https://r2.zendov.test");
        registry.add("cloudflare.r2.public-url", () -> "https://cdn.zendov.test");

        registry.add("frontend.url.registro.viaje", () -> "https://app.zendov.test/viajes");
        registry.add("jwt.secret.key", () -> "MTIzNDU2Nzg5MDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIzNDU2Nzg5MDEyMzQ1Njc4");
        registry.add("cors.allowed-origins", () -> "http://localhost:5173");
        registry.add("app.cookie.secure", () -> "false");
        registry.add("registration-token.secret", () -> "mySecretKeyForTestingPurposesThatIsLongEnough1234567890");
    }

    @TestConfiguration
    public static class ExternalCloudMocksConfig {

        @Bean
        @Primary
        public S3Client testS3Client() {
            S3Client client = mock(S3Client.class);
            lenient().when(client.listObjectsV2(any(ListObjectsV2Request.class)))
                    .thenReturn(ListObjectsV2Response.builder().isTruncated(false).build());
            lenient().when(client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                    .thenReturn(PutObjectResponse.builder().eTag("test-etag").build());
            lenient().when(client.deleteObject(any(DeleteObjectRequest.class)))
                    .thenReturn(DeleteObjectResponse.builder().build());
            return client;
        }

        @Bean
        @Primary
        public S3Presigner testS3Presigner() {
            return mock(S3Presigner.class);
        }

        @Bean
        @Primary
        public SesClient testSesClient() {
            SesClient client = mock(SesClient.class);
            lenient().when(client.sendEmail(any(SendEmailRequest.class)))
                    .thenReturn(SendEmailResponse.builder().messageId("test-ses-id").build());
            lenient().when(client.sendRawEmail(any(SendRawEmailRequest.class)))
                    .thenReturn(SendRawEmailResponse.builder().messageId("test-ses-raw-id").build());
            return client;
        }
    }
}
