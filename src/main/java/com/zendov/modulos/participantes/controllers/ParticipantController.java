package com.zendov.modulos.participantes.controllers;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.zendov.modulos.participantes.dtos.ParticipanteAdminDTO;
import com.zendov.modulos.participantes.dtos.ParticipanteRegistroDTO;
import com.zendov.modulos.participantes.dtos.ParticipanteResponseDTO;
import com.zendov.modulos.participantes.dtos.ParticipanteSinGrupoDTO;
import com.zendov.modulos.participantes.dtos.EvaluacionEstadoResponseDTO;
import com.zendov.core.config.ApiRoutes;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.RateLimitingService;
import com.zendov.modulos.participantes.services.ParticipantService;

import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.data.domain.Pageable;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/participantes")
public class ParticipantController {

	private final ParticipantService service;
	private final RateLimitingService rateLimitingService;

	@Autowired
	public ParticipantController(ParticipantService service, RateLimitingService rateLimitingService) {
		this.service = Objects.requireNonNull(service, "service no puede ser null");
		this.rateLimitingService = rateLimitingService != null ? rateLimitingService : new RateLimitingService();
	}

	public ParticipantController(ParticipantService service) {
		this(service, new RateLimitingService());
	}

	// ==========================================================
	// 1. ENDPOINT : Listar todos los participantes (Admin)
	// ==========================================================
	@GetMapping
	public ResponseEntity<Object> listarTodos(
			@RequestParam(required = false) Integer page,
			@RequestParam(required = false) Integer size,
			Pageable pageable) {
		if (page != null || size != null) {
			return ResponseEntity.ok(service.listarTodosPaginado(pageable));
		}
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
	public ResponseEntity<ParticipanteResponseDTO> registrar(
			@RequestBody @Valid ParticipanteRegistroDTO dto,
			HttpServletRequest httpRequest) {
		String clientIp = rateLimitingService.resolveClientIp(httpRequest);
		String tenantId = TenantContext.getCurrentTenant();
		String tenantKey = (tenantId != null && !tenantId.isBlank()) ? tenantId : "unknown";
		rateLimitingService.checkAllowedInMemory("participantes:register:ip:" + clientIp, 10);
		rateLimitingService.checkAllowedInMemory("participantes:register:tenant:" + tenantKey, 60);

		ParticipanteResponseDTO respuesta = service.registrarParticipante(dto);
		return ResponseEntity.status(HttpStatus.CREATED).body(respuesta);
	}

	// ==========================================================
	// 4. ENDPOINT : Evaluar estado del participante tras asignación logística
	// ==========================================================
	@PostMapping("/{id}/evaluar-estado")
	public ResponseEntity<EvaluacionEstadoResponseDTO> evaluarEstado(@PathVariable UUID id) {
		return ResponseEntity.ok(service.evaluarEstado(id));
	}

}