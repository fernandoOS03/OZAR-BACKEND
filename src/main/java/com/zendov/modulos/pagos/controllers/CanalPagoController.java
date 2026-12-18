package com.zendov.modulos.pagos.controllers;

import com.zendov.core.config.ApiRoutes;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.annotations.RequiresModule;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.pagos.dtos.CanalPagoDTO;
import com.zendov.modulos.pagos.dtos.CanalPagoRequestDTO;
import com.zendov.modulos.pagos.enums.TipoMetodoPago;
import com.zendov.modulos.pagos.services.CanalPagoService;
import com.zendov.shared.enums.ModuloEnum;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/pagos/canales")
@RequiredArgsConstructor
@RequiresModule(ModuloEnum.PAGOS)
public class CanalPagoController {

    private final CanalPagoService service;
    private final TenantOwnershipGuard tenantOwnershipGuard;

    @GetMapping
    public ResponseEntity<List<CanalPagoDTO>> listarTodos() {
        assertOwnership();
        return ResponseEntity.ok(service.listarTodos());
    }

    @GetMapping("/activos")
    public ResponseEntity<List<CanalPagoDTO>> listarActivos() {
        assertOwnership();
        return ResponseEntity.ok(service.listarHabilitados());
    }

    @GetMapping("/por-tipo")
    public ResponseEntity<List<CanalPagoDTO>> listarPorTipo(@RequestParam TipoMetodoPago tipo) {
        assertOwnership();
        return ResponseEntity.ok(service.listarPorTipo(tipo));
    }

    @PostMapping
    public ResponseEntity<CanalPagoDTO> crear(@RequestBody @Valid CanalPagoRequestDTO dto) {
        assertOwnership();
        return ResponseEntity.status(HttpStatus.CREATED).body(service.crear(dto));
    }

    @PutMapping("/{id}")
    public ResponseEntity<CanalPagoDTO> actualizar(
            @PathVariable UUID id,
            @RequestBody @Valid CanalPagoRequestDTO dto) {
        assertOwnership();
        return ResponseEntity.ok(service.actualizar(id, dto));
    }

    @PatchMapping("/{id}/deshabilitar")
    public ResponseEntity<Void> deshabilitar(@PathVariable UUID id) {
        assertOwnership();
        service.deshabilitar(id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable UUID id) {
        assertOwnership();
        service.eliminar(id);
        return ResponseEntity.noContent().build();
    }

    private void assertOwnership() {
        tenantOwnershipGuard.assertCurrentUserOwnsTenant(TenantContext.getCurrentTenant());
    }
}
