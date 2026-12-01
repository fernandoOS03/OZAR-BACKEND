package com.zendov.modulos.scanner.controllers;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.zendov.modulos.scanner.dtos.ActualizarBeneficioRequestDTO;
import com.zendov.modulos.scanner.dtos.BeneficioResponseDTO;
import com.zendov.modulos.scanner.dtos.CrearBeneficioRequestDTO;
import com.zendov.core.config.ApiRoutes;
import com.zendov.core.security.annotations.RequiresModule;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.scanner.services.BeneficioService;
import com.zendov.shared.enums.ModuloEnum;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/scanner")
@RequiresModule(ModuloEnum.CHECKIN)
@RequiredArgsConstructor
public class BeneficioController {

    private final BeneficioService beneficioService;
    private final TenantOwnershipGuard tenantOwnershipGuard;

    @PostMapping("/eventos/{eventoId}/beneficios")
    public ResponseEntity<BeneficioResponseDTO> crearBeneficio(
            @PathVariable UUID eventoId,
            @RequestBody @Valid CrearBeneficioRequestDTO request) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(eventoId);
        tenantOwnershipGuard.assertEventoEditable(eventoId);
        BeneficioResponseDTO response = beneficioService.crearBeneficio(eventoId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/eventos/{eventoId}/beneficios")
    public ResponseEntity<List<BeneficioResponseDTO>> listarPorEvento(
            @PathVariable UUID eventoId) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(eventoId);
        List<BeneficioResponseDTO> response = beneficioService.listarPorEvento(eventoId);
        return ResponseEntity.ok(response);
    }

    @PutMapping("/eventos/{eventoId}/beneficios/{id}")
    public ResponseEntity<BeneficioResponseDTO> actualizarBeneficio(
            @PathVariable UUID eventoId,
            @PathVariable UUID id,
            @RequestBody @Valid ActualizarBeneficioRequestDTO request) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(eventoId);
        tenantOwnershipGuard.assertEventoEditable(eventoId);
        BeneficioResponseDTO response = beneficioService.actualizarBeneficio(eventoId, id, request);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/eventos/{eventoId}/beneficios/{id}")
    public ResponseEntity<Void> desactivarBeneficio(
            @PathVariable UUID eventoId,
            @PathVariable UUID id) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(eventoId);
        tenantOwnershipGuard.assertEventoEditable(eventoId);
        beneficioService.desactivarBeneficio(eventoId, id);
        return ResponseEntity.noContent().build();
    }
}
