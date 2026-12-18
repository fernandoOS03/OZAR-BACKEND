package com.zendov.modulos.eventos.controllers;

import com.zendov.core.config.ApiRoutes;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.eventos.dtos.ActualizarBannerRequestDTO;
import com.zendov.modulos.eventos.dtos.EventoFormConfigRequestDTO;
import com.zendov.modulos.eventos.dtos.EventoRequestDTO;
import com.zendov.modulos.eventos.dtos.EventoResponseDTO;
import com.zendov.modulos.eventos.dtos.FormularioPublicoResponseDTO;
import com.zendov.modulos.eventos.services.EventoService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/eventos")
@RequiredArgsConstructor
public class EventoController {

    private final EventoService eventoService;
    private final TenantOwnershipGuard tenantOwnershipGuard;

    // ==========================================================
    // 1. ENDPOINT : Listar eventos (filtrado por organizador para SCOPE_USER)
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
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(id);
        return ResponseEntity.ok(eventoService.obtenerEventoPorId(id));
    }

    // ==========================================================
    // 3. ENDPOINT : Obtener datos básicos de un evento por ID (sin métricas)
    // ==========================================================
    @GetMapping("/{id}/basico")
    public ResponseEntity<EventoResponseDTO> obtenerEventoBasico(@PathVariable UUID id) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(id);
        return ResponseEntity.ok(eventoService.obtenerEventoPorIdBasico(id));
    }

    // ==========================================================
    // 4. ENDPOINT : Crear nuevo evento y aprovisionar su esquema (Tenant)
    // ==========================================================
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<EventoResponseDTO> crearEvento(@Valid @RequestBody EventoRequestDTO requestDTO) {
        EventoResponseDTO nuevoEvento = eventoService.crearEvento(requestDTO);
        return new ResponseEntity<>(nuevoEvento, HttpStatus.CREATED);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<EventoResponseDTO> crearEventoConBanner(
            @Valid @RequestPart("evento") EventoRequestDTO requestDTO,
            @RequestPart(value = "banner", required = false) MultipartFile banner) {
        EventoResponseDTO nuevoEvento = eventoService.crearEvento(requestDTO, banner);
        return new ResponseEntity<>(nuevoEvento, HttpStatus.CREATED);
    }

    // ==========================================================
    // 5. ENDPOINT : Editar configuración y datos de un evento
    // ==========================================================
    @PutMapping("/{id}")
    public ResponseEntity<EventoResponseDTO> editarEvento(
            @PathVariable UUID id,
            @Valid @RequestBody EventoRequestDTO requestDTO) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(id);
        EventoResponseDTO eventoActualizado = eventoService.editarEvento(id, requestDTO);
        return ResponseEntity.ok(eventoActualizado);
    }

    // ==========================================================
    // 6. ENDPOINT : Eliminar lógicamente un evento (Soft Delete, activo=false)
    // ==========================================================
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminarEvento(@PathVariable UUID id) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(id);
        eventoService.eliminarEvento(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/finalizar")
    public ResponseEntity<EventoResponseDTO> finalizarEvento(@PathVariable UUID id) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(id);
        return ResponseEntity.ok(eventoService.finalizarEvento(id));
    }

    @PostMapping("/{id}/reabrir")
    public ResponseEntity<EventoResponseDTO> reabrirEvento(@PathVariable UUID id) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(id);
        return ResponseEntity.ok(eventoService.reabrirEvento(id));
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
            @Valid @RequestBody EventoFormConfigRequestDTO request) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(id);
        if (request.isEmptyPayload()) {
            throw new BadRequestException("La configuración visual no puede estar vacía");
        }
        eventoService.actualizarFormConfig(id, request.toJsonNode());
        return ResponseEntity.noContent().build();
    }

    // ==========================================================
    // 10. ENDPOINT : Publicar cambios del formulario / evento
    // ==========================================================
    @PostMapping({ "/{id}/publicar", "/{id}/publicar-cambios" })
    public ResponseEntity<Void> publicarCambiosPost(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) EventoFormConfigRequestDTO request) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(id);
        if (request != null && !request.isEmptyPayload()) {
            eventoService.actualizarFormConfig(id, request.toJsonNode());
        }
        return ResponseEntity.ok().build();
    }

    @PutMapping({ "/{id}/publicar", "/{id}/publicar-cambios" })
    public ResponseEntity<Void> publicarCambiosPut(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) EventoFormConfigRequestDTO request) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(id);
        if (request != null && !request.isEmptyPayload()) {
            eventoService.actualizarFormConfig(id, request.toJsonNode());
        }
        return ResponseEntity.ok().build();
    }

    // ==========================================================
    // 11. ENDPOINT : Actualizar o eliminar banner del evento
    // ==========================================================
    @PatchMapping("/{id}/banner")
    public ResponseEntity<EventoResponseDTO> actualizarBanner(
            @PathVariable UUID id,
            @Valid @RequestBody ActualizarBannerRequestDTO request) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(id);
        EventoResponseDTO eventoActualizado = eventoService.actualizarBanner(id, request.getBannerUrl());
        return ResponseEntity.ok(eventoActualizado);
    }
}
