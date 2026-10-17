package com.goodNews.genesis;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.TestPropertySource;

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
    "jwt.secretString.key=mySecretKeyForTestingPurposesThatIsLongEnough1234567890",
    "cors.allowed-origins=*",
    "registration-token.secret=mySecretKeyForTestingPurposesThatIsLongEnough1234567890"
})
class GenesisApplicationTests {

    @MockBean
    private DataSource dataSource;

    @Test
    void contextLoads() {
    }

}

