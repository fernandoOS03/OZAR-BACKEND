package com.zendov.modulos.notificaciones.controllers;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.zendov.core.config.ApiRoutes;
import com.zendov.core.security.annotations.RequiresModule;
import com.zendov.modulos.notificaciones.dtos.PlantillaNotificacionRequestDTO;
import com.zendov.modulos.notificaciones.dtos.PlantillaNotificacionResponseDTO;
import com.zendov.modulos.notificaciones.services.PlantillaNotificacionService;
import com.zendov.shared.enums.CanalNotificacionEnum;
import com.zendov.shared.enums.ModuloEnum;
import com.zendov.shared.enums.TipoDisparadorEnum;

import jakarta.validation.Valid;

@RestController
@RequestMapping({
        ApiRoutes.API_V1 + "/notificaciones/plantillas",
        ApiRoutes.API_V1 + "/correos/plantillas"
})
@RequiresModule(ModuloEnum.NOTIFICACIONES)
public class PlantillaNotificacionController {

    private final PlantillaNotificacionService plantillaNotificacionService;

    public PlantillaNotificacionController(PlantillaNotificacionService plantillaNotificacionService) {
        this.plantillaNotificacionService = plantillaNotificacionService;
    }

    @GetMapping
    public ResponseEntity<List<PlantillaNotificacionResponseDTO>> listarTodas() {
        return ResponseEntity.ok(plantillaNotificacionService.listarTodas());
    }

    @GetMapping("/{id}")
    public ResponseEntity<PlantillaNotificacionResponseDTO> obtenerPorId(@PathVariable UUID id) {
        return ResponseEntity.ok(plantillaNotificacionService.obtenerPorId(id));
    }

    @GetMapping("/canal/{canal}")
    public ResponseEntity<List<PlantillaNotificacionResponseDTO>> listarPorCanal(
            @PathVariable CanalNotificacionEnum canal) {
        return ResponseEntity.ok(plantillaNotificacionService.listarPorCanal(canal));
    }

    @GetMapping("/disparador/{disparador}")
    public ResponseEntity<List<PlantillaNotificacionResponseDTO>> listarPorDisparador(
            @PathVariable TipoDisparadorEnum disparador) {
        return ResponseEntity.ok(plantillaNotificacionService.listarPorDisparador(disparador));
    }

    @PostMapping
    public ResponseEntity<PlantillaNotificacionResponseDTO> crear(
            @Valid @RequestBody PlantillaNotificacionRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(plantillaNotificacionService.crear(dto));
    }

    @PutMapping("/{id}")
    public ResponseEntity<PlantillaNotificacionResponseDTO> actualizar(
            @PathVariable UUID id,
            @Valid @RequestBody PlantillaNotificacionRequestDTO dto) {
        return ResponseEntity.ok(plantillaNotificacionService.actualizar(id, dto));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable UUID id) {
        plantillaNotificacionService.eliminar(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/disparadores")
    public ResponseEntity<List<String>> listarDisparadores() {
        List<String> disparadores = Arrays.stream(TipoDisparadorEnum.values())
                .map(Enum::name)
                .toList();
        return ResponseEntity.ok(disparadores);
    }

    @GetMapping("/canales")
    public ResponseEntity<List<String>> listarCanales() {
        List<String> canales = Arrays.stream(CanalNotificacionEnum.values())
                .map(Enum::name)
                .toList();
        return ResponseEntity.ok(canales);
    }

    @GetMapping("/preview/{id}")
    public ResponseEntity<Map<String, String>> preview(@PathVariable UUID id) {
        String content = plantillaNotificacionService.previewConEjemplo(id);
        String safeContent = content != null ? content : "";
        return ResponseEntity.ok()
                .header("Content-Security-Policy", "default-src 'none'; img-src https:")
                .body(Map.of(
                        "preview", safeContent,
                        "html", safeContent));
    }

    @GetMapping(value = {"/preview/{id}/html", "/preview/{id}/render"}, produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> previewHtml(@PathVariable UUID id) {
        String content = plantillaNotificacionService.previewConEjemplo(id);
        String safeContent = content != null ? content : "";
        return ResponseEntity.ok()
                .header("Content-Security-Policy", "default-src 'none'; img-src https:")
                .header("X-Content-Type-Options", "nosniff")
                .body(safeContent);
    }
}
