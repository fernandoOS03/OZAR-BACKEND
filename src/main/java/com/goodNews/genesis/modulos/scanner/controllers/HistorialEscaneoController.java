package com.goodNews.genesis.modulos.scanner.controllers;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.goodNews.genesis.core.config.ApiRoutes;
import com.goodNews.genesis.modulos.scanner.dtos.ParticipanteHistorialDTO;
import com.goodNews.genesis.modulos.scanner.services.HistorialEscaneoService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/admin/eventos")
@RequiredArgsConstructor
public class HistorialEscaneoController {

    private final HistorialEscaneoService historialEscaneoService;

    /**
     * Endpoint administrativo para obtener el historial matricial de escaneos
     * de participantes y el estado de entrega de sus beneficios.
     *
     * GET /api/v1/admin/eventos/{eventoId}/historial
     */
    @GetMapping("/{eventoId}/historial")
    public ResponseEntity<List<ParticipanteHistorialDTO>> obtenerHistorial(
            @PathVariable UUID eventoId) {
        List<ParticipanteHistorialDTO> response = historialEscaneoService.obtenerHistorialEventos(eventoId);
        return ResponseEntity.ok(response);
    }
}
