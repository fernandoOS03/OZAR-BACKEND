package com.goodNews.genesis.modulos.scanner.controllers;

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

import com.goodNews.genesis.modulos.scanner.dtos.ActualizarBeneficioRequestDTO;
import com.goodNews.genesis.modulos.scanner.dtos.BeneficioResponseDTO;
import com.goodNews.genesis.modulos.scanner.dtos.CrearBeneficioRequestDTO;
import com.goodNews.genesis.core.config.ApiRoutes;
import com.goodNews.genesis.modulos.scanner.services.BeneficioService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/scanner")
@RequiredArgsConstructor
public class BeneficioController {

    private final BeneficioService beneficioService;

    /**
     * Crea un nuevo beneficio entregable asignado a un evento específico.
     *
     * POST /api/v1/scanner/eventos/{eventoId}/beneficios
     */
    @PostMapping("/eventos/{eventoId}/beneficios")
    public ResponseEntity<BeneficioResponseDTO> crearBeneficio(
            @PathVariable UUID eventoId,
            @RequestBody @Valid CrearBeneficioRequestDTO request) {
        BeneficioResponseDTO response = beneficioService.crearBeneficio(eventoId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * Obtiene la lista de todos los beneficios configurados para un evento (activos e inactivos).
     *
     * GET /api/v1/scanner/eventos/{eventoId}/beneficios
     */
    @GetMapping("/eventos/{eventoId}/beneficios")
    public ResponseEntity<List<BeneficioResponseDTO>> listarPorEvento(
            @PathVariable UUID eventoId) {
        List<BeneficioResponseDTO> response = beneficioService.listarPorEvento(eventoId);
        return ResponseEntity.ok(response);
    }

    /**
     * Obtiene únicamente los beneficios activos (estado = true) habilitados para el evento.
     * Endpoint optimizado consumido por la aplicación móvil Ozar Events Scanner.
     *
     * GET /api/v1/scanner/eventos/{eventoId}/beneficios/activos
     */
    @GetMapping("/eventos/{eventoId}/beneficios/activos")
    public ResponseEntity<List<BeneficioResponseDTO>> listarActivosPorEvento(
            @PathVariable UUID eventoId) {
        List<BeneficioResponseDTO> response = beneficioService.listarActivosPorEvento(eventoId);
        return ResponseEntity.ok(response);
    }

    /**
     * Actualiza el nombre, orden o estado de un beneficio existente.
     *
     * PUT /api/v1/scanner/beneficios/{id}
     */
    @PutMapping("/beneficios/{id}")
    public ResponseEntity<BeneficioResponseDTO> actualizarBeneficio(
            @PathVariable UUID id,
            @RequestBody @Valid ActualizarBeneficioRequestDTO request) {
        BeneficioResponseDTO response = beneficioService.actualizarBeneficio(id, request);
        return ResponseEntity.ok(response);
    }

    /**
     * Desactiva un beneficio aplicando borrado lógico (actualiza el campo 'estado' a false).
     * Preserva íntegramente el historial de escaneos.
     *
     * DELETE /api/v1/scanner/beneficios/{id}
     */
    @DeleteMapping("/beneficios/{id}")
    public ResponseEntity<Void> desactivarBeneficio(@PathVariable UUID id) {
        beneficioService.desactivarBeneficio(id);
        return ResponseEntity.noContent().build();
    }
}
