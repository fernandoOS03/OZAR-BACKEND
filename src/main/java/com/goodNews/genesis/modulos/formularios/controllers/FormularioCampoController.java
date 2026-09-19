package com.goodNews.genesis.modulos.formularios.controllers;

import java.util.List;
import java.util.Map;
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

import com.goodNews.genesis.core.config.ApiRoutes;
import com.goodNews.genesis.modulos.formularios.dtos.DesdePlantillaRequestDTO;
import com.goodNews.genesis.modulos.formularios.dtos.FormularioCampoRequestDTO;
import com.goodNews.genesis.modulos.formularios.dtos.FormularioCampoResponseDTO;
import com.goodNews.genesis.modulos.formularios.services.FormularioCampoService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/formularios/campos")
@RequiredArgsConstructor
public class FormularioCampoController {

    private final FormularioCampoService service;

    // Este endpoint es público para que el frontend público (formulario de
    // registro)
    @GetMapping
    public ResponseEntity<List<FormularioCampoResponseDTO>> listarCampos() {
        return ResponseEntity.ok(service.listarCampos());
    }

    @PostMapping
    public ResponseEntity<FormularioCampoResponseDTO> crearCampo(
            @Valid @RequestBody FormularioCampoRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.crearCampo(dto));
    }

    /**
     * Crea en el formulario del evento los campos de la plantilla de un módulo (ej:
     * VIAJES).
     * Idempotente: las llaves ya existentes se omiten.
     */
    @PostMapping("/desde-plantilla")
    public ResponseEntity<List<FormularioCampoResponseDTO>> crearDesdePlantilla(
            @Valid @RequestBody DesdePlantillaRequestDTO dto) {
        return ResponseEntity.ok(service.crearDesdePlantilla(dto.modulo()));
    }

    @PutMapping("/{id}")
    public ResponseEntity<FormularioCampoResponseDTO> actualizarCampo(
            @PathVariable UUID id,
            @Valid @RequestBody FormularioCampoRequestDTO dto) {
        return ResponseEntity.ok(service.actualizarCampo(id, dto));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminarCampo(@PathVariable UUID id) {
        service.eliminarCampo(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/reorder")
    public ResponseEntity<Void> reordenarCampos(@RequestBody Map<String, List<UUID>> body) {
        service.reordenarCampos(body.getOrDefault("ids", List.of()));
        return ResponseEntity.ok().build();
    }
}
