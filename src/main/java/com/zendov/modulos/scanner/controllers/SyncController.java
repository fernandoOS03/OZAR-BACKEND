package com.zendov.modulos.scanner.controllers;

import com.zendov.core.config.ApiRoutes;
import com.zendov.core.security.annotations.RequiresModule;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.scanner.dtos.SyncDownloadResponseDTO;
import com.zendov.modulos.scanner.dtos.SyncUploadRequestDTO;
import com.zendov.modulos.scanner.dtos.SyncUploadResponseDTO;
import com.zendov.modulos.scanner.services.SyncService;
import com.zendov.shared.enums.ModuloEnum;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequiresModule(ModuloEnum.CHECKIN)
@RequiredArgsConstructor
public class SyncController {

    private final SyncService syncService;
    private final TenantOwnershipGuard tenantOwnershipGuard;

    // ==========================================================
    // Sincronizacion por Lotes (Upload de escaneos acumulados offline)
    // ==========================================================

    @PostMapping({ ApiRoutes.API_V1 + "/scanner/sync/upload", "/sync/upload" })
    public ResponseEntity<SyncUploadResponseDTO> uploadEscaneosBatch(
            @RequestBody @Valid SyncUploadRequestDTO request) {
        SyncUploadResponseDTO response = syncService.procesarLoteEscaneos(request);
        return ResponseEntity.ok(response);
    }

    // ==========================================================
    // Descarga de Estado Consolidado o Incremental (Download + Delta)
    // ==========================================================

    @GetMapping({ ApiRoutes.API_V1 + "/scanner/sync/download/{eventoId}", "/sync/download/{eventoId}" })
    public ResponseEntity<SyncDownloadResponseDTO> downloadEstado(
            @PathVariable UUID eventoId,
            @RequestParam(required = false) Long since,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(eventoId);
        SyncDownloadResponseDTO response = syncService.descargarEstadoConsolidado(eventoId, since, page, size);
        return ResponseEntity.ok(response);
    }
}
