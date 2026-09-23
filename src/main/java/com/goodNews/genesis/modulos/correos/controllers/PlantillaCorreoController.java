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

import com.goodNews.genesis.core.security.annotations.RequiresModule;
import com.goodNews.genesis.shared.enums.ModuloEnum;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/correos/plantillas")
@RequiredArgsConstructor
@RequiresModule(ModuloEnum.CORREOS)
public class PlantillaCorreoController {

    private final PlantillaCorreoService plantillaCorreoService;

    @GetMapping
    public ResponseEntity<List<PlantillaCorreoResponseDTO>> listarTodas() {
        return ResponseEntity.ok(plantillaCorreoService.listarTodas());
    }

    @GetMapping("/{id}")
    public ResponseEntity<PlantillaCorreoResponseDTO> obtenerPorId(@PathVariable UUID id) {
        return ResponseEntity.ok(plantillaCorreoService.obtenerPorId(id));
    }

    @PostMapping
    public ResponseEntity<PlantillaCorreoResponseDTO> crear(
            @Valid @RequestBody PlantillaCorreoRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(plantillaCorreoService.crear(dto));
    }

    @PutMapping("/{id}")
    public ResponseEntity<PlantillaCorreoResponseDTO> actualizar(
            @PathVariable UUID id,
            @Valid @RequestBody PlantillaCorreoRequestDTO dto) {
        return ResponseEntity.ok(plantillaCorreoService.actualizar(id, dto));
    }

    @GetMapping("/disparadores")
    public ResponseEntity<List<String>> listarDisparadores() {
        List<String> disparadores = Arrays.stream(TipoDisparadorEnum.values())
                .map(Enum::name)
                .toList();
        return ResponseEntity.ok(disparadores);
    }

    @GetMapping("/preview/{id}")
    public ResponseEntity<Map<String, String>> preview(@PathVariable UUID id) {
        String htmlPreview = plantillaCorreoService.previewConEjemplo(id);
        return ResponseEntity.ok(Map.of("html", htmlPreview));
    }
}
