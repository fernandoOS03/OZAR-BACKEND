package com.zendov.core.multitenancy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.flyway.enabled=false",
        "multitenancy.migrate-all-on-startup=false",
        "spring.datasource.hikari.connection-timeout=1500",
        "spring.datasource.hikari.initialization-fail-timeout=1",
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
class TenantDatabaseConstraintsIntegrationTest {

    private String testTenant;

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    @Autowired(required = false)
    private TenantMigrationService tenantMigrationService;

    @Autowired(required = false)
    private PlatformTransactionManager transactionManager;

    private static Boolean dbAvailable;

    @BeforeEach
    void setUp() {
        Assumptions.assumeTrue(isDatabaseAvailable(),
                "Base de datos PostgreSQL no disponible o no accesible. Se omite el test de integración de constraints.");

        // Cada ejecución usa un schema exclusivo creado por este test.
        testTenant = "evt_test_" + UUID.randomUUID().toString().replace("-", "");
        tenantMigrationService.initDatabaseForTenant(testTenant);
    }

    @AfterEach
    void tearDown() {
        if (isDatabaseAvailable()) {
            dropTestSchema();
        }
        TenantContext.clear();
    }

    private boolean isDatabaseAvailable() {
        if (dbAvailable != null) {
            return dbAvailable;
        }
        if (jdbcTemplate == null || tenantMigrationService == null) {
            dbAvailable = false;
            return false;
        }
        try {
            jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            dbAvailable = true;
        } catch (Exception e) {
            dbAvailable = false;
        }
        return dbAvailable;
    }

    private void dropTestSchema() {
        if (testTenant == null || !testTenant.matches("evt_test_[a-f0-9]{32}")) return;
        try {
            jdbcTemplate.execute("DROP SCHEMA IF EXISTS \"" + testTenant + "\" CASCADE");
        } catch (Exception ignored) {
        }
    }

    @Test
    @DisplayName("1. Soft-Delete vs Unique Index: Permite re-inscripción tras borrado lógico y bloquea duplicados activos")
    void testSoftDeleteVsUniqueIndexParticipantes() {
        String dni = "12345678";
        UUID partId1 = UUID.randomUUID();

        // 1. Insertar participante activo inicial con DNI 12345678
        String insertSql = String.format("""
                    INSERT INTO "%s".participantes (id, respuestas_dinamicas, fecha_registro, created_at, updated_at)
                    VALUES (?, (?)::jsonb, NOW(), NOW(), NOW())
                """, testTenant);

        assertDoesNotThrow(() -> {
            jdbcTemplate.update(insertSql, partId1, "{\"nroDocumento\": \"" + dni + "\"}");
        }, "La inserción del primer participante con DNI 12345678 debe ser exitosa");

        // 2. Aplicar soft-delete (deleted_at = NOW())
        String softDeleteSql = String.format("""
                    UPDATE "%s".participantes
                    SET deleted_at = NOW()
                    WHERE id = ?
                """, testTenant);

        int rowsUpdated = jdbcTemplate.update(softDeleteSql, partId1);
        assertEquals(1, rowsUpdated, "El participante debe haberse actualizado con soft-delete");

        // 3. Insertar nuevo participante activo con el mismo DNI 12345678
        UUID partId2 = UUID.randomUUID();
        assertDoesNotThrow(() -> {
            jdbcTemplate.update(insertSql, partId2, "{\"nroDocumento\": \"" + dni + "\"}");
        }, "Debe permitir registrar un nuevo participante activo con el mismo DNI si el anterior fue borrado lógicamente");

        // 4. Intentar insertar un tercer participante activo con el mismo DNI 12345678
        // mientras el segundo sigue activo
        UUID partId3 = UUID.randomUUID();
        assertThrows(DataIntegrityViolationException.class, () -> {
            jdbcTemplate.update(insertSql, partId3, "{\"nroDocumento\": \"" + dni + "\"}");
        }, "Debe lanzar DataIntegrityViolationException por colisión del índice único parcial con registros activos");
    }

    @Test
    @DisplayName("2. FK Circular diferida: Permite insertar grupo antes del participante maestro dentro de la misma transacción")
    void testFkCircularGruposMaestroDeferrable() {
        assertNotNull(transactionManager, "TransactionManager debe estar presente en el contexto");
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);

        UUID maestroId = UUID.randomUUID();
        UUID grupoId = UUID.randomUUID();

        String insertGrupoSql = String.format(
                """
                            INSERT INTO "%s".grupos (id, nombre, genero, edad_minima, edad_maxima, capacidad_max, maestro_id, created_at, updated_at)
                            VALUES (?, 'Grupo Pruebas DBA', 'MIXTO', 18, 50, 10, ?, NOW(), NOW())
                        """,
                testTenant);

        String insertParticipanteSql = String.format(
                """
                            INSERT INTO "%s".participantes (id, grupo_id, respuestas_dinamicas, fecha_registro, created_at, updated_at)
                            VALUES (?, ?, (?)::jsonb, NOW(), NOW(), NOW())
                        """,
                testTenant);

        assertDoesNotThrow(() -> {
            txTemplate.execute(status -> {
                // Paso A: Insertar el grupo apuntando a un maestro que aún no existe en
                // participantes
                // Si la FK no fuera DEFERRABLE INITIALLY DEFERRED, esta sentencia fallaría de
                // inmediato.
                jdbcTemplate.update(insertGrupoSql, grupoId, maestroId);

                // Paso B: Insertar el participante maestro completando la referencia circular
                jdbcTemplate.update(insertParticipanteSql, maestroId, grupoId, "{\"nroDocumento\": \"87654321\"}");

                return true;
            });
        }, "El commit de la transacción debe completarse sin error gracias a la FK DEFERRABLE INITIALLY DEFERRED");

        // Verificar que ambos registros persisten en base de datos
        Integer totalGrupos = jdbcTemplate.queryForObject(
                String.format("SELECT COUNT(*) FROM \"%s\".grupos WHERE id = ?", testTenant),
                Integer.class, grupoId);
        assertEquals(1, totalGrupos);

        Integer totalParticipantes = jdbcTemplate.queryForObject(
                String.format("SELECT COUNT(*) FROM \"%s\".participantes WHERE id = ?", testTenant),
                Integer.class, maestroId);
        assertEquals(1, totalParticipantes);
    }

    @Test
    @DisplayName("3. Optimización GIN: Verifica que idx_part_respuestas_gin utiliza jsonb_path_ops")
    void testIndiceGinJsonbPathOps() {
        String queryOpClassSql = """
                    SELECT opc.opcname
                    FROM pg_index i
                    JOIN pg_class c ON c.oid = i.indexrelid
                    JOIN pg_namespace n ON n.oid = c.relnamespace
                    JOIN pg_opclass opc ON opc.oid = i.indclass[0]
                    WHERE n.nspname = ? AND c.relname = 'idx_part_respuestas_gin'
                """;

        String opClass = jdbcTemplate.queryForObject(queryOpClassSql, String.class, testTenant);
        assertEquals("jsonb_path_ops", opClass,
                "El índice idx_part_respuestas_gin debe estar utilizando la clase de operadores jsonb_path_ops");
    }
}
