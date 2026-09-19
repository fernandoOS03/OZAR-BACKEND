package com.goodNews.genesis.modulos.correos.controllers;

import com.goodNews.genesis.core.config.ApiRoutes;
import com.goodNews.genesis.modulos.correos.dtos.PlantillaCorreoRequestDTO;
import com.goodNews.genesis.modulos.correos.dtos.PlantillaCorreoResponseDTO;
import com.goodNews.genesis.shared.enums.TipoDisparadorEnum;
import com.goodNews.genesis.modulos.correos.services.PlantillaCorreoService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Endpoints REST para la gestión de plantillas de correo por parte del administrador.
 *
 * <p>Todas las operaciones se ejecutan sobre el schema del tenant actual
 * (determinado por el header {@code X-Tenant-ID}).</p>
 */
@RestController
@RequestMapping(ApiRoutes.API_V1 + "/correos/plantillas")
@RequiredArgsConstructor
public class PlantillaCorreoController {

    private final PlantillaCorreoService plantillaCorreoService;

    // Lista todas las plantillas configuradas en el evento (tenant) actual.
    @GetMapping
    public ResponseEntity<List<PlantillaCorreoResponseDTO>> listarTodas() {
        return ResponseEntity.ok(plantillaCorreoService.listarTodas());
    }

    /**
     * Obtiene una plantilla específica por su ID.
     */
    @GetMapping("/{id}")
    public ResponseEntity<PlantillaCorreoResponseDTO> obtenerPorId(@PathVariable UUID id) {
        return ResponseEntity.ok(plantillaCorreoService.obtenerPorId(id));
    }

    /**
     * Crea una nueva plantilla de correo.
     * Solo debería usarse si el seed no la creó automáticamente.
     */
    @PostMapping
    public ResponseEntity<PlantillaCorreoResponseDTO> crear(
            @Valid @RequestBody PlantillaCorreoRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(plantillaCorreoService.crear(dto));
    }

    /**
     * Actualiza la configuración de una plantilla existente (asunto, cuerpo, switches).
     */
    @PutMapping("/{id}")
    public ResponseEntity<PlantillaCorreoResponseDTO> actualizar(
            @PathVariable UUID id,
            @Valid @RequestBody PlantillaCorreoRequestDTO dto) {
        return ResponseEntity.ok(plantillaCorreoService.actualizar(id, dto));
    }

    /**
     * Retorna la lista de todos los tipos de disparadores disponibles en el sistema.
     * Útil para que el frontend construya selectores sin hardcodear los valores.
     */
    @GetMapping("/disparadores")
    public ResponseEntity<List<String>> listarDisparadores() {
        List<String> disparadores = Arrays.stream(TipoDisparadorEnum.values())
                .map(Enum::name)
                .toList();
        return ResponseEntity.ok(disparadores);
    }

    /**
     * Retorna el HTML de la plantilla con los placeholders reemplazados por datos de ejemplo.
     * Pensado para la función "Vista previa" en el editor del administrador.
     */
    @GetMapping("/preview/{id}")
    public ResponseEntity<Map<String, String>> preview(@PathVariable UUID id) {
        String htmlPreview = plantillaCorreoService.previewConEjemplo(id);
        return ResponseEntity.ok(Map.of("html", htmlPreview));
    }
}
