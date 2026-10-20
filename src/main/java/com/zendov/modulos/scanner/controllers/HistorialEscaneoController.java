package com.zendov.modulos.scanner.controllers;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.zendov.core.config.ApiRoutes;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.scanner.dtos.ParticipanteHistorialDTO;
import com.zendov.modulos.scanner.services.HistorialEscaneoService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/admin/eventos")
@RequiredArgsConstructor
public class HistorialEscaneoController {

    private final HistorialEscaneoService historialEscaneoService;
    private final TenantOwnershipGuard tenantOwnershipGuard;

    @GetMapping("/{eventoId}/historial")
    public ResponseEntity<?> obtenerHistorial(
            @PathVariable UUID eventoId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            Pageable pageable) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(eventoId);
        if (page != null || size != null) {
            return ResponseEntity.ok(historialEscaneoService.obtenerHistorialEventosPaginado(eventoId, pageable));
        }
        List<ParticipanteHistorialDTO> response = historialEscaneoService.obtenerHistorialEventos(eventoId);
        return ResponseEntity.ok(response);
    }
}
