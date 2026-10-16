package com.goodNews.genesis.modulos.scanner.controllers;

import com.goodNews.genesis.core.config.ApiRoutes;
import com.goodNews.genesis.modulos.scanner.dtos.SyncDownloadResponseDTO;
import com.goodNews.genesis.modulos.scanner.dtos.SyncUploadRequestDTO;
import com.goodNews.genesis.modulos.scanner.dtos.SyncUploadResponseDTO;
import com.goodNews.genesis.modulos.scanner.services.SyncService;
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

    // ==========================================================
    // Sincronizacion por Lotes (Upload de escaneos acumulados offline)
    // ==========================================================

    @PostMapping({ApiRoutes.API_V1 + "/scanner/sync/upload", "/sync/upload"})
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

    @GetMapping({ApiRoutes.API_V1 + "/scanner/sync/download/{eventoId}", "/sync/download/{eventoId}"})
    public ResponseEntity<SyncDownloadResponseDTO> downloadEstado(
            @PathVariable UUID eventoId) {
        SyncDownloadResponseDTO response = syncService.descargarEstadoConsolidado(eventoId);
        return ResponseEntity.ok(response);
    }
}
