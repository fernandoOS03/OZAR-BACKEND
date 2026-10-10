package com.goodNews.genesis.modulos.hoteles.controllers;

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

import com.goodNews.genesis.core.config.ApiRoutes;
import com.goodNews.genesis.modulos.grupos.dtos.AsignacionResultadoDTO;
import com.goodNews.genesis.modulos.hoteles.dtos.HabitacionRequestDTO;
import com.goodNews.genesis.modulos.hoteles.dtos.HabitacionResponseDTO;
import com.goodNews.genesis.modulos.hoteles.dtos.HotelRequestDTO;
import com.goodNews.genesis.modulos.hoteles.dtos.HotelResponseDTO;
import com.goodNews.genesis.modulos.hoteles.services.HospedajeService;
import com.goodNews.genesis.modulos.hoteles.services.HotelService;

import com.goodNews.genesis.core.security.annotations.RequiresModule;
import com.goodNews.genesis.shared.enums.ModuloEnum;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/hoteles")
@RequiredArgsConstructor
@RequiresModule(ModuloEnum.HOSPEDAJE)
public class HotelController {

    private final HotelService hotelService;
    private final HospedajeService hospedajeService;

    @GetMapping
    public ResponseEntity<List<HotelResponseDTO>> listarTodos() {
        return ResponseEntity.ok(hotelService.listarTodos());
    }

    @GetMapping("/{id}")
    public ResponseEntity<HotelResponseDTO> obtenerPorId(@PathVariable UUID id) {
        return ResponseEntity.ok(hotelService.obtenerPorId(id));
    }

    @PostMapping
    public ResponseEntity<HotelResponseDTO> crearHotel(@Valid @RequestBody HotelRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(hotelService.crearHotel(dto));
    }

    @PutMapping("/{id}")
    public ResponseEntity<HotelResponseDTO> actualizarHotel(@PathVariable UUID id, @Valid @RequestBody HotelRequestDTO dto) {
        return ResponseEntity.ok(hotelService.actualizarHotel(id, dto));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminarHotel(@PathVariable UUID id) {
        hotelService.eliminarHotel(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{hotelId}/habitaciones")
    public ResponseEntity<HabitacionResponseDTO> agregarHabitacion(
            @PathVariable UUID hotelId,
            @Valid @RequestBody HabitacionRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(hotelService.agregarHabitacion(hotelId, dto));
    }

    @PutMapping("/{hotelId}/habitaciones/{habitacionId}")
    public ResponseEntity<HabitacionResponseDTO> actualizarHabitacion(
            @PathVariable UUID hotelId,
            @PathVariable UUID habitacionId,
            @Valid @RequestBody HabitacionRequestDTO dto) {
        return ResponseEntity.ok(hotelService.actualizarHabitacion(hotelId, habitacionId, dto));
    }

    @DeleteMapping("/{hotelId}/habitaciones/{habitacionId}")
    public ResponseEntity<Void> eliminarHabitacion(
            @PathVariable UUID hotelId,
            @PathVariable UUID habitacionId) {
        hotelService.eliminarHabitacion(hotelId, habitacionId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/asignar/{participanteId}/habitacion/{habitacionId}")
    public ResponseEntity<Void> asignarManual(
            @PathVariable UUID participanteId,
            @PathVariable UUID habitacionId) {
        hospedajeService.asignarManual(participanteId, habitacionId);
        return ResponseEntity.ok().build();
    }

    @DeleteMapping("/asignar/{participanteId}")
    public ResponseEntity<Void> desasignar(@PathVariable UUID participanteId) {
        hospedajeService.desasignar(participanteId);
        return ResponseEntity.ok().build();
    }


    @PostMapping("/asignar/grupo/{grupoId}/habitacion/{habitacionId}")
    public ResponseEntity<Void> asignarGrupoAHabitacion(
            @PathVariable UUID grupoId,
            @PathVariable UUID habitacionId) {
        hospedajeService.asignarGrupoAHabitacion(grupoId, habitacionId);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/asignar-masivo")
    public ResponseEntity<AsignacionResultadoDTO> asignarMasivo() {
        AsignacionResultadoDTO resultado = hotelService.asignarHabitacionesMasivo();
        return ResponseEntity.ok(resultado);
    }
}
