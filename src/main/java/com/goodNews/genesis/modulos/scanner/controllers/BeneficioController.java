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

    @PostMapping("/eventos/{eventoId}/beneficios")
    public ResponseEntity<BeneficioResponseDTO> crearBeneficio(
            @PathVariable UUID eventoId,
            @RequestBody @Valid CrearBeneficioRequestDTO request) {
        BeneficioResponseDTO response = beneficioService.crearBeneficio(eventoId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/eventos/{eventoId}/beneficios")
    public ResponseEntity<List<BeneficioResponseDTO>> listarPorEvento(
            @PathVariable UUID eventoId) {
        List<BeneficioResponseDTO> response = beneficioService.listarPorEvento(eventoId);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/eventos/{eventoId}/beneficios/activos")
    public ResponseEntity<List<BeneficioResponseDTO>> listarActivosPorEvento(
            @PathVariable UUID eventoId) {
        List<BeneficioResponseDTO> response = beneficioService.listarActivosPorEvento(eventoId);
        return ResponseEntity.ok(response);
    }

    @PutMapping("/beneficios/{id}")
    public ResponseEntity<BeneficioResponseDTO> actualizarBeneficio(
            @PathVariable UUID id,
            @RequestBody @Valid ActualizarBeneficioRequestDTO request) {
        BeneficioResponseDTO response = beneficioService.actualizarBeneficio(id, request);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/beneficios/{id}")
    public ResponseEntity<Void> desactivarBeneficio(@PathVariable UUID id) {
        beneficioService.desactivarBeneficio(id);
        return ResponseEntity.noContent().build();
    }
}
