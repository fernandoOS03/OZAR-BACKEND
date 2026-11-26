package com.zendov.modulos.scanner.controllers;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.zendov.core.config.ApiRoutes;
import com.zendov.core.security.annotations.RequiresModule;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.scanner.dtos.ParticipanteHistorialDTO;
import com.zendov.modulos.scanner.services.HistorialEscaneoService;
import com.zendov.shared.enums.ModuloEnum;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/admin/eventos")
@RequiresModule(ModuloEnum.CHECKIN)
@RequiredArgsConstructor
public class HistorialEscaneoController {

    private final HistorialEscaneoService historialEscaneoService;
    private final TenantOwnershipGuard tenantOwnershipGuard;

    @GetMapping("/{eventoId}/historial")
    public ResponseEntity<Page<ParticipanteHistorialDTO>> obtenerHistorial(
            @PathVariable UUID eventoId,
            @RequestParam(required = false) String search,
            @PageableDefault(size = 25) Pageable pageable) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(eventoId);
        if (pageable.getPageSize() > 100) {
            throw new com.zendov.core.exceptions.BadRequestException(
                    "El tamaño máximo de página es 100");
        }
        return ResponseEntity.ok(
                historialEscaneoService.obtenerHistorialEventosPaginado(
                        eventoId, search, pageable));
    }
}
