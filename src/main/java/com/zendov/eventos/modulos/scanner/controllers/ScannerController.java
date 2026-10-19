package com.zendov.eventos.modulos.scanner.controllers;

import com.zendov.eventos.modulos.scanner.dtos.CrearStaffRequestDTO;
import com.zendov.eventos.modulos.scanner.dtos.CrearStaffResponseDTO;
import com.zendov.eventos.modulos.scanner.dtos.StaffLoginRequestDTO;
import com.zendov.eventos.modulos.scanner.dtos.StaffLoginResponseDTO;
import com.zendov.eventos.modulos.scanner.services.StaffService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.zendov.eventos.core.config.ApiRoutes;
import com.zendov.eventos.modulos.scanner.dtos.StaffResponseDTO;
import java.util.List;

import java.util.UUID;

import com.zendov.eventos.modulos.scanner.dtos.RegistrarEscaneoRequestDTO;
import com.zendov.eventos.modulos.scanner.dtos.RegistrarEscaneoResponseDTO;
import com.zendov.eventos.modulos.scanner.services.EscaneoService;
import java.security.Principal;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/scanner")
@RequiredArgsConstructor
public class ScannerController {

    private final StaffService staffService;
    private final EscaneoService escaneoService;

    // ==========================================================
    // Auth (Pública - usada por la app móvil)
    // ==========================================================

    @PostMapping("/auth")
    public ResponseEntity<StaffLoginResponseDTO> loginStaff(
            @RequestBody @Valid StaffLoginRequestDTO request,
            @RequestHeader(value = "X-Tenant-ID", required = false) String tenantHeader) {
        return ResponseEntity.ok(staffService.login(request, tenantHeader));
    }

    // ==========================================================
    // Gestión de Staff (Protegida - solo admins web)
    // ==========================================================

    @PostMapping("/eventos/{eventoId}/staff")
    public ResponseEntity<CrearStaffResponseDTO> crearStaff(
            @PathVariable UUID eventoId,
            @RequestBody @Valid CrearStaffRequestDTO request) {
        CrearStaffResponseDTO response = staffService.crearStaff(eventoId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/eventos/{eventoId}/staff")
    public ResponseEntity<List<StaffResponseDTO>> listarStaffPorEvento(
            @PathVariable UUID eventoId) {
        List<StaffResponseDTO> response = staffService.listarStaffPorEvento(eventoId);
        return ResponseEntity.ok(response);
    }

    // ==========================================================
    // Operaciones de Escaneo (usadas por la App Móvil)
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
