package com.goodNews.genesis.modulos.correos.controllers;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.goodNews.genesis.modulos.correos.dtos.PlantillaCorreoRequestDTO;
import com.goodNews.genesis.modulos.correos.dtos.PlantillaCorreoResponseDTO;
import com.goodNews.genesis.modulos.correos.services.PlantillaCorreoService;
import com.goodNews.genesis.shared.enums.TipoDisparadorEnum;



/**
 * @deprecated Controlador retirado en favor de {@link PlantillaNotificacionController}.
 * Las rutas {@code /api/v1/correos/plantillas} y {@code /api/v1/notificaciones/plantillas}
 * son atendidas directamente por {@link PlantillaNotificacionController} con soporte multicanal
 * y retrocompatibilidad total sin conflicto de URLs en Spring MVC.
 */
@Deprecated
public class PlantillaCorreoController {

    private final PlantillaCorreoService plantillaCorreoService;

    public PlantillaCorreoController(PlantillaCorreoService plantillaCorreoService) {
        this.plantillaCorreoService = plantillaCorreoService;
    }

    public ResponseEntity<List<PlantillaCorreoResponseDTO>> listarTodas() {
        return ResponseEntity.ok(plantillaCorreoService.listarTodas());
    }

    public ResponseEntity<PlantillaCorreoResponseDTO> obtenerPorId(UUID id) {
        return ResponseEntity.ok(plantillaCorreoService.obtenerPorId(id));
    }

    public ResponseEntity<PlantillaCorreoResponseDTO> crear(PlantillaCorreoRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(plantillaCorreoService.crear(dto));
    }

    public ResponseEntity<PlantillaCorreoResponseDTO> actualizar(UUID id, PlantillaCorreoRequestDTO dto) {
        return ResponseEntity.ok(plantillaCorreoService.actualizar(id, dto));
    }

    public ResponseEntity<List<String>> listarDisparadores() {
        List<String> disparadores = Arrays.stream(TipoDisparadorEnum.values())
                .map(Enum::name)
                .toList();
        return ResponseEntity.ok(disparadores);
    }

    public ResponseEntity<Map<String, String>> preview(UUID id) {
        String htmlPreview = plantillaCorreoService.previewConEjemplo(id);
        return ResponseEntity.ok(Map.of("html", htmlPreview));
    }
}
