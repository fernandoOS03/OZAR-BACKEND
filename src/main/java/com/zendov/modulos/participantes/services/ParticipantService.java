package com.zendov.modulos.participantes.services;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.regex.Pattern;


import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.multitenancy.TenantMigrationService;
import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.SecurityHelper;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.formularios.repositories.FormularioCampoRepository;
import com.zendov.modulos.formularios.services.FormularioCampoService;
import com.zendov.modulos.pagos.entities.AccountPayEntity;
import com.zendov.modulos.pagos.repositories.AccountPayRepository;
import com.zendov.modulos.participantes.dtos.ParticipanteAdminDTO;
import com.zendov.modulos.participantes.dtos.ParticipanteRegistroDTO;
import com.zendov.modulos.participantes.dtos.ParticipanteResponseDTO;
import com.zendov.modulos.participantes.dtos.ParticipanteSinGrupoDTO;
import com.zendov.modulos.participantes.dtos.EvaluacionEstadoResponseDTO;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.viajes.dtos.ActualizarViajeDTO;
import com.zendov.modulos.viajes.dtos.VerificacionResponseDTO;
import com.zendov.modulos.viajes.dtos.VerificarViajeDTO;
import com.zendov.modulos.viajes.services.ViajeService;
import com.zendov.shared.services.CatalogoService;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;

import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@Transactional
public class ParticipantService {

	private static final int MAX_CAMPOS_RESPUESTA = 100;
	private static final int MAX_LONGITUD_STRING = 2000;
	private static final int MAX_PROFUNDIDAD = 2;
	private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

	@Value("${frontend.url.registro.viaje}")
	private String urlToUpdate;

	@Value("${cloudflare.r2.public-url:}")
	private String storagePublicUrl;

	private final ParticipantRepository participantRepository;
	private final ViajeService viajeService;
	private final SecurityHelper securityHelper;
	private final ApplicationEventPublisher applicationEventPublisher;
	private final EventoRepository eventoRepository;
	private final FormularioCampoRepository formularioCampoRepository;
	private final ParticipantStateContextService participantStateContextService;
	private final CatalogoService catalogoService;
	private final TenantMigrationService tenantMigrationService;
	private final AccountPayRepository accountPayRepository;

	@Autowired
	public ParticipantService(
			ParticipantRepository participantRepository,
			ViajeService viajeService,
			SecurityHelper securityHelper,
			ApplicationEventPublisher applicationEventPublisher,
			EventoRepository eventoRepository,
			FormularioCampoRepository formularioCampoRepository,
			ParticipantStateContextService participantStateContextService,
			CatalogoService catalogoService,
			TenantMigrationService tenantMigrationService,
			AccountPayRepository accountPayRepository) {
		this.participantRepository = participantRepository;
		this.viajeService = viajeService;
		this.securityHelper = securityHelper;
		this.applicationEventPublisher = applicationEventPublisher;
		this.eventoRepository = eventoRepository;
		this.formularioCampoRepository = formularioCampoRepository;
		this.participantStateContextService = participantStateContextService;
		this.catalogoService = catalogoService;
		this.tenantMigrationService = tenantMigrationService;
		this.accountPayRepository = accountPayRepository;
	}

	public ParticipantService(
			ParticipantRepository participantRepository,
			ViajeService viajeService,
			SecurityHelper securityHelper,
			ApplicationEventPublisher applicationEventPublisher,
			EventoRepository eventoRepository,
			FormularioCampoRepository formularioCampoRepository,
			ParticipantStateContextService participantStateContextService,
			CatalogoService catalogoService,
			TenantMigrationService tenantMigrationService) {
		this(
				participantRepository,
				viajeService,
				securityHelper,
				applicationEventPublisher,
				eventoRepository,
				formularioCampoRepository,
				participantStateContextService,
				catalogoService,
				tenantMigrationService,
				null);
	}

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	private FormularioCampoService formularioCampoService;

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	private FormularioRespuestasValidator formularioRespuestasValidator;

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	private com.zendov.core.security.guards.TenantOwnershipGuard tenantOwnershipGuard;

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	private com.zendov.modulos.reportes.services.ReportesService reportesService;

	private FormularioRespuestasValidator getValidator() {
		if (formularioRespuestasValidator != null) {
			return formularioRespuestasValidator;
		}
		return new FormularioRespuestasValidator(
				formularioCampoRepository,
				formularioCampoService,
				catalogoService,
				storagePublicUrl);
	}

	private void invalidarCacheReportes(UUID eventoId) {
		if (reportesService == null || eventoId == null) {
			return;
		}
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					ejecutarInvalidacionCacheReportes(eventoId);
				}
			});
		} else {
			ejecutarInvalidacionCacheReportes(eventoId);
		}
	}

	private void ejecutarInvalidacionCacheReportes(UUID eventoId) {
		try {
			reportesService.invalidarCacheEvento(eventoId);
		} catch (Exception e) {
			log.warn("No se pudo invalidar la caché de reportes para el evento {}: {}", eventoId, e.getMessage(), e);
		}
	}

	private void assertOwnership() {
		String currentTenant = TenantContext.getCurrentTenant();
		if (tenantOwnershipGuard != null && currentTenant != null && !TenantContext.DEFAULT_TENANT.equalsIgnoreCase(currentTenant)) {
			tenantOwnershipGuard.assertCurrentUserOwnsTenant(currentTenant);
		}
	}

	void validarRespuestasDinamicas(Map<String, Object> respuestas) {
		getValidator().validarRespuestasDinamicas(respuestas);
	}

	private static final List<com.zendov.shared.enums.EstadoGeneralEnum> ESTADOS_ASIGNABLES = List.of(
			com.zendov.shared.enums.EstadoGeneralEnum.CONFIRMADO,
			com.zendov.shared.enums.EstadoGeneralEnum.COMPLETADO
	);

	private static final java.util.Set<String> PROPIEDADES_ORDENABLES = java.util.Set.of(
			"id",
			"codigoViaje",
			"estadoGeneral",
			"estadoPago",
			"estadoTransporte",
			"estadoGrupo",
			"estadoHospedaje",
			"categoriaTarifa",
			"fechaRegistro",
			"createdAt",
			"updatedAt"
	);

	private org.springframework.data.domain.Sort sanitizeSort(org.springframework.data.domain.Sort sort) {
		if (sort == null || sort.isUnsorted()) {
			return org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.ASC, "createdAt");
		}
		List<org.springframework.data.domain.Sort.Order> ordenesValidos = new ArrayList<>();
		for (org.springframework.data.domain.Sort.Order order : sort) {
			if (PROPIEDADES_ORDENABLES.contains(order.getProperty())) {
				ordenesValidos.add(order);
			}
		}
		if (ordenesValidos.isEmpty()) {
			return org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.ASC, "createdAt");
		}
		return org.springframework.data.domain.Sort.by(ordenesValidos);
	}

	public List<ParticipanteAdminDTO> listarTodos() {
		assertOwnership();
		org.springframework.data.domain.Pageable bounded = org.springframework.data.domain.PageRequest.of(
				0, 100, sanitizeSort(null));
		org.springframework.data.domain.Page<ParticipantsEntity> page = participantRepository.findAllWithRelations(bounded);
		List<ParticipantsEntity> participantes = (page != null)
				? page.getContent()
				: participantRepository.findAllWithRelations();
		if (participantes.size() > 100) {
			participantes = participantes.subList(0, 100);
		}
		return participantes
				.stream()
				.map(ParticipanteAdminDTO::new)
				.toList();
	}

	@Transactional(readOnly = true)
	public org.springframework.data.domain.Page<ParticipanteAdminDTO> listarTodosPaginado(org.springframework.data.domain.Pageable pageable) {
		assertOwnership();
		int maxPageSize = (pageable != null && pageable.getPageSize() > 0)
				? Math.min(pageable.getPageSize(), 100)
				: 100;
		int pageNumber = pageable != null ? pageable.getPageNumber() : 0;
		org.springframework.data.domain.Sort sort = pageable != null ? sanitizeSort(pageable.getSort()) : sanitizeSort(null);
		org.springframework.data.domain.Pageable boundedPageable = org.springframework.data.domain.PageRequest.of(
				pageNumber,
				maxPageSize,
				sort);
		return participantRepository.findAllWithRelations(boundedPageable)
				.map(ParticipanteAdminDTO::new);
	}

	public List<ParticipanteSinGrupoDTO> listarSinGrupo() {
		return participantRepository.findByGrupoIsNullAndEstadoGeneralInWithRelations(ESTADOS_ASIGNABLES)
				.stream()
				.map(ParticipanteSinGrupoDTO::new)
				.toList();
	}

	public List<ParticipanteAdminDTO> listarSinHabitacion() {
		return participantRepository.findByHabitacionIsNullAndEstadoGeneralInWithRelations(ESTADOS_ASIGNABLES)
				.stream()
				.map(ParticipanteAdminDTO::new)
				.toList();
	}

	public ParticipanteResponseDTO registrarParticipante(ParticipanteRegistroDTO dto) {
		if (Boolean.TRUE.equals(dto.origenAdmin())) {
			CustomUserDetails currentUser = securityHelper.getCurrentUser();
			if (currentUser == null) {
				throw new BadRequestException("Usuario no autenticado");
			}
			if (currentUser.isStaff()) {
				throw new AccessDeniedException(
						"Acceso denegado: un token de staff no puede registrar participantes como administrador");
			}
			String tenantId = TenantContext.getCurrentTenant();
			if (tenantId == null || tenantId.isBlank() || TenantContext.DEFAULT_TENANT.equalsIgnoreCase(tenantId)) {
				throw new BadRequestException("El tenant del evento es obligatorio");
			}
			assertOwnership();
		}

		Map<String, Object> respuestas = dto.respuestasDinamicas() != null
				? new HashMap<>(dto.respuestasDinamicas())
				: new HashMap<>();

		validarRespuestasDinamicas(respuestas);

		Object nroDocRaw = respuestas.get("nroDocumento");
		if (nroDocRaw != null && !(nroDocRaw instanceof String)) {
			throw new BadRequestException("nroDocumento debe ser texto");
		}
		String nroDoc = (String) nroDocRaw;
		if (nroDoc != null && participantRepository.existsByNroDocumento(nroDoc)) {
			throw new BadRequestException("El participante con este documento ya está registrado.");
		}

		try {
			ParticipanteRegistroDTO dtoSanitizado = new ParticipanteRegistroDTO(respuestas, dto.viaje(),
					dto.origenAdmin());
			return guardarParticipante(dtoSanitizado);
		} catch (DataIntegrityViolationException e) {
			if (esViolacionUnica(e)) {
				throw new BadRequestException("El participante con este documento ya está registrado.");
			}
			throw e;
		}
	}

	private boolean esViolacionUnica(DataIntegrityViolationException exception) {
		Throwable cause = exception;
		while (cause != null) {
			if (cause instanceof SQLException sqlException
					&& "23505".equals(sqlException.getSQLState())) {
				return true;
			}
			cause = cause.getCause();
		}
		return false;
	}

	private ParticipanteResponseDTO guardarParticipante(ParticipanteRegistroDTO dto) {

		ParticipantsEntity participante = new ParticipantsEntity();
		participante.setRespuestasDinamicas(dto.respuestasDinamicas());

		participante = participantRepository.saveAndFlush(participante);

		String tenantId = TenantContext.getCurrentTenant();
		EventoEntity evento = null;
		UUID eventoId = null;
		if (tenantId != null && !tenantId.equals(TenantContext.DEFAULT_TENANT)) {
			evento = eventoRepository.findByTenantId(tenantId).orElse(null);
			if (evento != null) {
				eventoId = evento.getId();
			}
		}

		applicationEventPublisher.publishEvent(
				new com.zendov.shared.events.ParticipanteRegistradoEvent(
						this, participante.getId(), dto, eventoId, participante, evento));

		if (evento != null) {
			participantStateContextService.recalcularEstado(participante, evento);
			ParticipantsEntity actualizado = participantRepository.save(participante);
			if (actualizado != null) {
				participante = actualizado;
			}
		}

		invalidarCacheReportes(eventoId);

		return new ParticipanteResponseDTO(participante);
	}

	public VerificacionResponseDTO verificarCodigoViaje(VerificarViajeDTO dto) {
		return viajeService.verificarCodigoViaje(dto);
	}

	public ActualizarViajeDTO actualizarViajeParticipante(ActualizarViajeDTO dto, UUID id) {
		return viajeService.actualizarViajeParticipante(dto, id);
	}

	public EvaluacionEstadoResponseDTO evaluarEstado(UUID participanteId) {
		ParticipantsEntity participante = participantRepository.findById(participanteId)
				.orElseThrow(() -> new ResourceNotFoundException("Participante no encontrado: " + participanteId));

		String tenantId = TenantContext.getCurrentTenant();
		if (tenantId != null && !tenantId.equals(TenantContext.DEFAULT_TENANT)) {
			EventoEntity evento = eventoRepository.findByTenantId(tenantId).orElse(null);
			if (evento != null) {
				participantStateContextService.recalcularYNotificar(participante, evento);
				participante = participantRepository.save(participante);
			}
		}

		return new EvaluacionEstadoResponseDTO(participante);
	}

	/**
	 * Retira al participante del conjunto operativo sin borrar sus datos
	 * históricos.
	 * La operación sólo es válida dentro de un tenant de evento y no permite dejar
	 * referencias estructurales que hagan inconsistente el modelo.
	 */
	public void eliminarParticipante(UUID participanteId) {
		assertOwnership();
		String tenantId = TenantContext.getCurrentTenant();
		if (tenantId == null || tenantId.isBlank() || TenantContext.DEFAULT_TENANT.equalsIgnoreCase(tenantId)) {
			throw new BadRequestException("El tenant del evento es obligatorio para eliminar un participante");
		}
		EventoEntity evento = eventoRepository.findByTenantId(tenantId)
				.orElseThrow(() -> new BadRequestException("El tenant no corresponde a un evento válido"));

		AccountPayEntity lockedAccount = accountPayRepository != null
				? accountPayRepository.findByParticipanteIdForUpdate(participanteId).orElse(null)
				: null;

		ParticipantsEntity participante = participantRepository.findById(participanteId)
				.orElseThrow(() -> new ResourceNotFoundException("Participante no encontrado: " + participanteId));
		AccountPayEntity accountPay = lockedAccount != null ? lockedAccount : participante.getAccountPay();
		if (accountPay != null
				&& accountPay.getTotalAbonado() != null
				&& accountPay.getTotalAbonado().compareTo(BigDecimal.ZERO) > 0) {
			throw new BadRequestException("No se puede eliminar un participante con abonos activos registrados. Anule primero sus transacciones.");
		}
		if (participantRepository.existsAsGroupMaster(participanteId)) {
			throw new BadRequestException("No se puede eliminar un participante que es maestro de un grupo");
		}
		if (participantRepository.existsWithPaidTransactions(participanteId)) {
			throw new BadRequestException("No se puede eliminar un participante con pagos registrados");
		}
		participante.setDeletedAt(java.time.LocalDateTime.now());
		participantRepository.save(participante);
		invalidarCacheReportes(evento.getId());
	}

}
