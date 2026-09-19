package com.goodNews.genesis.modulos.eventos.controllers;

import com.goodNews.genesis.core.config.ApiRoutes;
import com.goodNews.genesis.modulos.eventos.dtos.EventoRequestDTO;
import com.goodNews.genesis.modulos.eventos.dtos.EventoResponseDTO;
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

    @GetMapping
    public ResponseEntity<List<EventoResponseDTO>> listarEventos() {
        return ResponseEntity.ok(eventoService.obtenerTodosLosEventos());
    }

    @GetMapping("/{id}")
    public ResponseEntity<EventoResponseDTO> obtenerEvento(@PathVariable UUID id) {
        return ResponseEntity.ok(eventoService.obtenerEventoPorId(id));
    }

    @GetMapping("/{id}/basico")
    public ResponseEntity<EventoResponseDTO> obtenerEventoBasico(@PathVariable UUID id) {
        return ResponseEntity.ok(eventoService.obtenerEventoPorIdBasico(id));
    }

    @PostMapping
    public ResponseEntity<EventoResponseDTO> crearEvento(@Valid @RequestBody EventoRequestDTO requestDTO) {
        EventoResponseDTO nuevoEvento = eventoService.crearEvento(requestDTO);
        return new ResponseEntity<>(nuevoEvento, HttpStatus.CREATED);
    }

    @PutMapping("/{id}")
    public ResponseEntity<EventoResponseDTO> editarEvento(
            @PathVariable UUID id,
            @Valid @RequestBody EventoRequestDTO requestDTO) {
        EventoResponseDTO eventoActualizado = eventoService.editarEvento(id, requestDTO);
        return ResponseEntity.ok(eventoActualizado);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminarEvento(@PathVariable UUID id) {
        eventoService.eliminarEvento(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/slug/{slug}")
    public ResponseEntity<EventoResponseDTO> obtenerEventoPorSlug(@PathVariable String slug) {
        return ResponseEntity.ok(eventoService.obtenerEventoPorSlug(slug));
    }
}
