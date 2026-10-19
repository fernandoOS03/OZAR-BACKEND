package com.zendov.eventos.core.multitenancy;

import com.zendov.eventos.core.config.ApiRoutes;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Controlador para operaciones de sistema/administración relacionadas con multitenancy.
 */
@Slf4j
@RestController
@RequestMapping(ApiRoutes.API_V1 + "/admin/migrations")
public class SystemMigrationController {

    private final TenantMigrationService tenantMigrationService;

    public SystemMigrationController(TenantMigrationService tenantMigrationService) {
        this.tenantMigrationService = tenantMigrationService;
    }

    /**
     * Endpoint manual para forzar la ejecución de migraciones de Flyway
     * en todos los tenants (esquemas) existentes.
     * Reemplaza la ejecución automática en el arranque de la aplicación.
     * 
     * Seguridad: Este endpoint debería estar protegido solo para administradores de sistema (ej. ROLE_SUPERADMIN)
     */
    @PostMapping("/sync-tenants")
    public ResponseEntity<Map<String, String>> syncAllTenants() {
        log.info("Iniciando sincronización manual de migraciones para todos los tenants...");
        tenantMigrationService.migrateAllTenants();
        log.info("Sincronización manual de migraciones completada.");
        return ResponseEntity.ok(Map.of("message", "Migración de todos los tenants completada exitosamente."));
    }
}
