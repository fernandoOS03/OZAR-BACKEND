package com.goodNews.genesis.modulos.participantes.controllers;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.goodNews.genesis.modulos.viajes.dtos.ActualizarViajeDTO;
import com.goodNews.genesis.modulos.viajes.dtos.VerificarViajeDTO;
import com.goodNews.genesis.modulos.viajes.dtos.VerificacionResponseDTO;
import com.goodNews.genesis.modulos.participantes.dtos.ParticipanteAdminDTO;
import com.goodNews.genesis.modulos.participantes.dtos.ParticipanteRegistroDTO;
import com.goodNews.genesis.modulos.participantes.dtos.ParticipanteResponseDTO;
import com.goodNews.genesis.modulos.participantes.dtos.ParticipanteSinGrupoDTO;
import com.goodNews.genesis.modulos.participantes.dtos.EvaluacionEstadoResponseDTO;
import com.goodNews.genesis.core.config.ApiRoutes;
import com.goodNews.genesis.modulos.participantes.services.ParticipantService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/participantes")
@RequiredArgsConstructor
public class ParticipantController {

	private final ParticipantService service;

	// ==========================================================
	// 1. ENDPOINT : Listar todos los participantes (Admin)
	// ==========================================================
	@GetMapping
	public ResponseEntity<List<ParticipanteAdminDTO>> listarTodos() {
		List<ParticipanteAdminDTO> participantes = service.listarTodos();
		return ResponseEntity.ok(participantes);
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> eliminar(@PathVariable UUID id) {
		service.eliminarParticipante(id);
		return ResponseEntity.noContent().build();
	}

	// ==========================================================
	// 2. ENDPOINT : Listar participantes SIN grupo (Admin)
	// Respeta el tenant via X-Tenant-ID header.
	// ==========================================================
	@GetMapping("/sin-grupo")
	public ResponseEntity<List<ParticipanteSinGrupoDTO>> listarSinGrupo() {
		return ResponseEntity.ok(service.listarSinGrupo());
	}

	// ==========================================================
	// 3. ENDPOINT : Listar participantes SIN habitación (Admin)
	// Usado por el módulo de hoteles para mostrar solo los que aún
	// no tienen habitación asignada.
	// ==========================================================
	@GetMapping("/sin-habitacion")
	public ResponseEntity<List<ParticipanteAdminDTO>> listarSinHabitacion() {
		return ResponseEntity.ok(service.listarSinHabitacion());
	}

	// ==========================================================
	// 2. ENDPOINT DE REGISTRO: El participante se registra a sí mismo.
	// Si el body trae origenAdmin=true exige token (alto desde el panel).
	// ==========================================================
	@PostMapping
	public ResponseEntity<ParticipanteResponseDTO> registrar(@RequestBody @Valid ParticipanteRegistroDTO dto) {
		ParticipanteResponseDTO respuesta = service.registrarParticipante(dto);
		return ResponseEntity.status(HttpStatus.CREATED).body(respuesta);
	}

	// ==========================================================
	// 4. ENDPOINT PÚBLICO: Verificar nroDocumento + código de viaje
	// ==========================================================
	@PostMapping("/viaje/verificar")
	public ResponseEntity<VerificacionResponseDTO> verificarCodigo(
			@RequestBody @Valid VerificarViajeDTO dto) {
		return ResponseEntity.ok(service.verificarCodigoViaje(dto));
	}

	// ==========================================================
	// 5. ENDPOINT PÚBLICO: El participante actualiza su viaje (usa ID del paso anterior)
	// ==========================================================
	@PatchMapping("/viaje/{id}")
	public ResponseEntity<ActualizarViajeDTO> actualizarViaje(
			@PathVariable UUID id,
			@RequestBody @Valid ActualizarViajeDTO dto) {
		return ResponseEntity.ok(service.actualizarViajeParticipante(dto, id));
	}

	// ==========================================================
	// 6. ENDPOINT : Evaluar estado del participante tras asignación logística
	// ==========================================================
	@PostMapping("/{id}/evaluar-estado")
	public ResponseEntity<EvaluacionEstadoResponseDTO> evaluarEstado(@PathVariable UUID id) {
		return ResponseEntity.ok(service.evaluarEstado(id));
	}

}