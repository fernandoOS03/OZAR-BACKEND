package com.zendov.core.multitenancy;

import com.zendov.core.config.ApiRoutes;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

/**
 * Controlador para operaciones de sistema/administración relacionadas con multitenancy.
 * Protegido mediante clave de infraestructura interna (X-Internal-Migration-Key).
 */
@Slf4j
@RestController
@RequestMapping(ApiRoutes.API_V1 + "/admin/migrations")
public class SystemMigrationController {

    private final TenantMigrationService tenantMigrationService;
    private final String internalMigrationKey;

    public SystemMigrationController(
            TenantMigrationService tenantMigrationService,
            @Value("${internal.migration.key:${INTERNAL_MIGRATION_KEY:}}") String internalMigrationKey) {
        this.tenantMigrationService = tenantMigrationService;
        this.internalMigrationKey = internalMigrationKey;
    }

    /**
     * Endpoint manual para forzar la ejecución de migraciones de Flyway
     * en todos los tenants (esquemas) existentes.
     * 
     * Seguridad (AUTH-08, TENANT-04): Requiere cabecera X-Internal-Migration-Key
     * validada en tiempo constante contra la variable INTERNAL_MIGRATION_KEY.
     */
    @PostMapping("/sync-tenants")
    public ResponseEntity<Map<String, String>> syncAllTenants(
            @RequestHeader(value = "X-Internal-Migration-Key", required = false) String providedKey) {

        if (internalMigrationKey == null || internalMigrationKey.isBlank() || providedKey == null || providedKey.isBlank()) {
            log.warn("[SystemMigrationController] Intento no autorizado de ejecutar migraciones: clave interna no provista o no configurada");
            throw new AccessDeniedException("Acceso denegado: clave de migración interna no provista o inválida");
        }

        byte[] expectedBytes = internalMigrationKey.getBytes(StandardCharsets.UTF_8);
        byte[] providedBytes = providedKey.getBytes(StandardCharsets.UTF_8);

        if (!MessageDigest.isEqual(expectedBytes, providedBytes)) {
            log.warn("[SystemMigrationController] Intento no autorizado de ejecutar migraciones: clave interna inválida");
            throw new AccessDeniedException("Acceso denegado: clave de migración interna inválida");
        }

        log.info("Iniciando sincronización manual de migraciones para todos los tenants...");
        tenantMigrationService.migrateAllTenants();
        log.info("Sincronización manual de migraciones completada.");
        return ResponseEntity.ok(Map.of("message", "Migración de todos los tenants completada exitosamente."));
    }
}
