package com.zendov.modulos.pagos.controllers;

import com.zendov.core.config.ApiRoutes;
import com.zendov.modulos.pagos.dtos.TarifaRequestDTO;
import com.zendov.modulos.pagos.dtos.TarifaResponseDTO;
import com.zendov.modulos.pagos.services.TarifaConfigService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import com.zendov.core.security.annotations.RequiresModule;
import com.zendov.shared.enums.ModuloEnum;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.guards.TenantOwnershipGuard;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/tarifas")
@RequiredArgsConstructor
@RequiresModule(ModuloEnum.PAGOS)
public class TarifaConfigController {

    private final TarifaConfigService service;
    private final TenantOwnershipGuard tenantOwnershipGuard;

    @PostMapping
    public ResponseEntity<TarifaResponseDTO> crearTarifa(@RequestBody @Valid TarifaRequestDTO dto) {
        assertOwnership();
        TarifaResponseDTO response = service.crearTarifa(dto);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<List<TarifaResponseDTO>> listarTodas() {
        assertOwnership();
        List<TarifaResponseDTO> response = service.listarTodas();
        return ResponseEntity.ok(response);
    }

    private void assertOwnership() {
        tenantOwnershipGuard.assertCurrentUserOwnsTenant(TenantContext.getCurrentTenant());
    }
}
