package com.goodNews.genesis.modulos.eventos.controllers;

import com.fasterxml.jackson.databind.JsonNode;
import com.goodNews.genesis.core.config.ApiRoutes;
import com.goodNews.genesis.modulos.eventos.dtos.EventoRequestDTO;
import com.goodNews.genesis.modulos.eventos.dtos.EventoResponseDTO;
import com.goodNews.genesis.modulos.eventos.dtos.FormConfigRequestDTO;
import com.goodNews.genesis.modulos.eventos.dtos.FormularioPublicoResponseDTO;
import com.goodNews.genesis.modulos.eventos.services.EventoService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/eventos")
@RequiredArgsConstructor
public class EventoController {

    private final EventoService eventoService;

    // ==========================================================
    // 1. ENDPOINT : Listar todos los eventos
    // ==========================================================
    @GetMapping
    public ResponseEntity<List<EventoResponseDTO>> listarEventos() {
        return ResponseEntity.ok(eventoService.obtenerTodosLosEventos());
    }

    // ==========================================================
    // 2. ENDPOINT : Obtener detalle completo de un evento por ID
    // ==========================================================
    @GetMapping("/{id}")
    public ResponseEntity<EventoResponseDTO> obtenerEvento(@PathVariable UUID id) {
        return ResponseEntity.ok(eventoService.obtenerEventoPorId(id));
    }

    // ==========================================================
    // 3. ENDPOINT : Obtener datos básicos de un evento por ID (sin métricas)
    // ==========================================================
    @GetMapping("/{id}/basico")
    public ResponseEntity<EventoResponseDTO> obtenerEventoBasico(@PathVariable UUID id) {
        return ResponseEntity.ok(eventoService.obtenerEventoPorIdBasico(id));
    }

    // ==========================================================
    // 4. ENDPOINT : Crear nuevo evento y aprovisionar su esquema (Tenant)
    // ==========================================================
    @PostMapping
    public ResponseEntity<EventoResponseDTO> crearEvento(@Valid @RequestBody EventoRequestDTO requestDTO) {
        EventoResponseDTO nuevoEvento = eventoService.crearEvento(requestDTO);
        return new ResponseEntity<>(nuevoEvento, HttpStatus.CREATED);
    }

    // ==========================================================
    // 5. ENDPOINT : Editar configuración y datos de un evento
    // ==========================================================
    @PutMapping("/{id}")
    public ResponseEntity<EventoResponseDTO> editarEvento(
            @PathVariable UUID id,
            @Valid @RequestBody EventoRequestDTO requestDTO) {
        EventoResponseDTO eventoActualizado = eventoService.editarEvento(id, requestDTO);
        return ResponseEntity.ok(eventoActualizado);
    }

    // ==========================================================
    // 6. ENDPOINT : Eliminar lógicamente un evento (Soft Delete, activo=false)
    // ==========================================================
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminarEvento(@PathVariable UUID id) {
        eventoService.eliminarEvento(id);
        return ResponseEntity.noContent().build();
    }

    // ==========================================================
    // 7. ENDPOINT PÚBLICO : Obtener evento por su Slug amigable
    // ==========================================================
    @GetMapping("/slug/{slug}")
    public ResponseEntity<EventoResponseDTO> obtenerEventoPorSlug(@PathVariable String slug) {
        return ResponseEntity.ok(eventoService.obtenerEventoPorSlug(slug));
    }

    // ==========================================================
    // 8. ENDPOINT PÚBLICO : Formulario de registro completo
    // ==========================================================
    @GetMapping("/slug/{slug}/formulario")
    public ResponseEntity<FormularioPublicoResponseDTO> obtenerFormularioPorSlug(@PathVariable String slug) {
        return ResponseEntity.ok(eventoService.obtenerFormularioPublico(slug));
    }

    // ==========================================================
    // 9. ENDPOINT : Guardar la configuración visual del formulario
    // ==========================================================
    @PutMapping("/{id}/form-config")
    public ResponseEntity<Void> actualizarFormConfig(
            @PathVariable UUID id,
            @RequestBody JsonNode request) {
        eventoService.actualizarFormConfig(id, request);
        return ResponseEntity.noContent().build();
    }

    // ==========================================================
    // 10. ENDPOINT : Publicar cambios del formulario / evento
    // ==========================================================
    @PostMapping({"/{id}/publicar", "/{id}/publicar-cambios"})
    public ResponseEntity<Void> publicarCambiosPost(
            @PathVariable UUID id,
            @RequestBody(required = false) JsonNode request) {
        if (request != null && !request.isNull() && !request.isEmpty()) {
            eventoService.actualizarFormConfig(id, request);
        }
        return ResponseEntity.ok().build();
    }

    @PutMapping({"/{id}/publicar", "/{id}/publicar-cambios"})
    public ResponseEntity<Void> publicarCambiosPut(
            @PathVariable UUID id,
            @RequestBody(required = false) JsonNode request) {
        if (request != null && !request.isNull() && !request.isEmpty()) {
            eventoService.actualizarFormConfig(id, request);
        }
        return ResponseEntity.ok().build();
    }
}
