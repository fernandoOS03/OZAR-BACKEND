package com.zendov.modulos.scanner.controllers;

import com.zendov.core.security.RateLimitingService;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.scanner.dtos.CrearStaffRequestDTO;
import com.zendov.modulos.scanner.dtos.CrearStaffResponseDTO;
import com.zendov.modulos.scanner.dtos.StaffLoginRequestDTO;
import com.zendov.modulos.scanner.dtos.StaffLoginResponseDTO;
import com.zendov.modulos.scanner.services.StaffService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.zendov.core.config.ApiRoutes;
import com.zendov.modulos.scanner.dtos.StaffResponseDTO;
import java.util.List;

import java.util.UUID;

import com.zendov.modulos.scanner.dtos.RegistrarEscaneoRequestDTO;
import com.zendov.modulos.scanner.dtos.RegistrarEscaneoResponseDTO;
import com.zendov.modulos.scanner.services.EscaneoService;
import java.security.Principal;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/scanner")
@RequiredArgsConstructor
public class ScannerController {

    private final StaffService staffService;
    private final EscaneoService escaneoService;
    private final RateLimitingService rateLimitingService;
    private final TenantOwnershipGuard tenantOwnershipGuard;

    // ==========================================================
    // Auth (Pública - usada por la app móvil)
    // ==========================================================

    @PostMapping("/auth")
    public ResponseEntity<StaffLoginResponseDTO> loginStaff(
            @RequestBody @Valid StaffLoginRequestDTO request,
            @RequestHeader(value = "X-Tenant-ID", required = false) String tenantHeader,
            HttpServletRequest httpRequest) {
        String clientIp = rateLimitingService.resolveClientIp(httpRequest);
        return ResponseEntity.ok(staffService.login(request, tenantHeader, clientIp));
    }

    // ==========================================================
    // Gestión de Staff (Protegida - solo usuarios autenticados web)
    // ==========================================================

    @PostMapping("/eventos/{eventoId}/staff")
    public ResponseEntity<CrearStaffResponseDTO> crearStaff(
            @PathVariable UUID eventoId,
            @RequestBody @Valid CrearStaffRequestDTO request) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(eventoId);
        CrearStaffResponseDTO response = staffService.crearStaff(eventoId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/eventos/{eventoId}/staff")
    public ResponseEntity<List<StaffResponseDTO>> listarStaffPorEvento(
            @PathVariable UUID eventoId) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(eventoId);
        List<StaffResponseDTO> response = staffService.listarStaffPorEvento(eventoId);
        return ResponseEntity.ok(response);
    }

    // ==========================================================
    // Operaciones de Escaneo (usadas por la App Móvil y Web)
    // ==========================================================

    @PostMapping("/escaneos")
    public ResponseEntity<RegistrarEscaneoResponseDTO> registrarEscaneo(
            @RequestBody @Valid RegistrarEscaneoRequestDTO request,
            Principal principal) {
        String staffDoc = principal != null ? principal.getName() : null;
        RegistrarEscaneoResponseDTO response = escaneoService.registrarEscaneo(request, staffDoc);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
