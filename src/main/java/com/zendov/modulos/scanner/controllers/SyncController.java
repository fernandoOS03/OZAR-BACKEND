package com.zendov.modulos.scanner.controllers;

import com.zendov.core.config.ApiRoutes;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.scanner.dtos.SyncDownloadResponseDTO;
import com.zendov.modulos.scanner.dtos.SyncUploadRequestDTO;
import com.zendov.modulos.scanner.dtos.SyncUploadResponseDTO;
import com.zendov.modulos.scanner.services.SyncService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class SyncController {

    private final SyncService syncService;
    private final TenantOwnershipGuard tenantOwnershipGuard;

    // ==========================================================
    // Sincronizacion por Lotes (Upload de escaneos acumulados offline)
    // ==========================================================

    @PostMapping({ ApiRoutes.API_V1 + "/scanner/sync/upload", "/sync/upload" })
    public ResponseEntity<SyncUploadResponseDTO> uploadEscaneosBatch(
            @RequestBody @Valid SyncUploadRequestDTO request,
            Principal principal) {
        String staffDoc = principal != null ? principal.getName() : null;
        SyncUploadResponseDTO response = syncService.procesarLoteEscaneos(request, staffDoc);
        return ResponseEntity.ok(response);
    }

    // ==========================================================
    // Descarga de Estado Consolidado (Download)
    // ==========================================================

    @GetMapping({ ApiRoutes.API_V1 + "/scanner/sync/download/{eventoId}", "/sync/download/{eventoId}" })
    public ResponseEntity<SyncDownloadResponseDTO> downloadEstado(
            @PathVariable UUID eventoId) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(eventoId);
        SyncDownloadResponseDTO response = syncService.descargarEstadoConsolidado(eventoId);
        return ResponseEntity.ok(response);
    }
}
