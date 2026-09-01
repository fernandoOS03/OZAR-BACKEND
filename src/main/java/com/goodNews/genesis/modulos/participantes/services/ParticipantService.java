package com.goodNews.genesis.modulos.participantes.services;


import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import com.goodNews.genesis.core.exceptions.BadRequestException;
import com.goodNews.genesis.core.multitenancy.TenantContext;
import com.goodNews.genesis.core.security.CustomUserDetails;
import com.goodNews.genesis.core.security.SecurityHelper;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.formularios.entities.FormularioCampoEntity;
import com.goodNews.genesis.modulos.formularios.enums.TipoCampoEnum;
import com.goodNews.genesis.modulos.formularios.repositories.FormularioCampoRepository;
import com.goodNews.genesis.modulos.participantes.dtos.ParticipanteAdminDTO;
import com.goodNews.genesis.modulos.participantes.dtos.ParticipanteRegistroDTO;
import com.goodNews.genesis.modulos.participantes.dtos.ParticipanteResponseDTO;
import com.goodNews.genesis.modulos.participantes.dtos.ParticipanteSinGrupoDTO;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.modulos.viajes.dtos.ActualizarViajeDTO;
import com.goodNews.genesis.modulos.viajes.dtos.VerificacionResponseDTO;
import com.goodNews.genesis.modulos.viajes.dtos.VerificarViajeDTO;
import com.goodNews.genesis.modulos.viajes.services.ViajeService;
import com.goodNews.genesis.shared.services.CatalogoService;
import com.goodNews.genesis.shared.services.EstadoGeneralService;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;


@Service
@Transactional
@RequiredArgsConstructor
public class ParticipantService {

	@Value("${frontend.url.registro.viaje}")
	private String urlToUpdate;

	private final ParticipantRepository participantRepository;
	private final ViajeService viajeService;
	private final SecurityHelper securityHelper;
	private final ApplicationEventPublisher applicationEventPublisher;
	private final EventoRepository eventoRepository;
	private final FormularioCampoRepository formularioCampoRepository;
	private final EstadoGeneralService estadoGeneralService;
	private final CatalogoService catalogoService;

	// ==========================================================
	// Validación de campos dinámicos y esenciales
	// ==========================================================
	private void validarRespuestasDinamicas(java.util.Map<String, Object> respuestas) {
		List<FormularioCampoEntity> campos = formularioCampoRepository.findAllByOrderByOrdenAsc();
		
		for (FormularioCampoEntity campo : campos) {
			String llave = campo.getLlave();
			TipoCampoEnum tipo = campo.getTipo();
			com.fasterxml.jackson.databind.JsonNode reglas = campo.getReglasValidacion();

			// Campo DOCUMENTO compuesto: la data se captura en las llaves tipoDocumento/nroDocumento
			boolean esCampoDocumento = tipo == TipoCampoEnum.DOCUMENTO
					|| (reglas != null && reglas.has("dataSource")
						&& "DOCUMENTO".equals(reglas.get("dataSource").asText()));
			if (esCampoDocumento) {
				validarDocumento(respuestas, campo.getEtiqueta());
				continue;
			}

			Object valor = respuestas.get(llave);

			// 1. Validar requerido
			if (campo.getRequerido()) {
				if (valor == null || valor.toString().trim().isEmpty()) {
					throw new BadRequestException("El campo '" + campo.getEtiqueta() + "' es obligatorio.");
				}
			}

			// Si el valor está presente, aplicar reglas
			if (valor != null && !valor.toString().trim().isEmpty()) {
				String valorStr = valor.toString();

				// 2. Validar opciones para SELECT, RADIO, CHECKBOX (match case-insensitive)
				if (tipo == TipoCampoEnum.SELECT || tipo == TipoCampoEnum.RADIO) {
					List<String> opciones = campo.getOpciones();
					if (opciones != null && !opciones.isEmpty()) {
						boolean opcionValida = opciones.stream().anyMatch(op -> op.equalsIgnoreCase(valorStr));
						if (!opcionValida) {
							throw new BadRequestException("El valor '" + valorStr + "' no es una opción válida para '" + campo.getEtiqueta() + "'.");
						}
					}
				} else if (tipo == TipoCampoEnum.CHECKBOX) {
					List<String> opciones = campo.getOpciones();
					if (opciones != null && !opciones.isEmpty()) {
						if (valor instanceof java.util.Collection) {
							java.util.Collection<?> col = (java.util.Collection<?>) valor;
							for (Object item : col) {
								if (item != null && opciones.stream().noneMatch(op -> op.equalsIgnoreCase(item.toString()))) {
									throw new BadRequestException("El valor '" + item + "' no es una opción válida para '" + campo.getEtiqueta() + "'.");
								}
							}
						} else {
							boolean opcionValida = opciones.stream().anyMatch(op -> op.equalsIgnoreCase(valorStr));
							if (!opcionValida) {
								throw new BadRequestException("El valor '" + valorStr + "' no es una opción válida para '" + campo.getEtiqueta() + "'.");
							}
						}
					}
				}

				// 3. Validar reglas de reglasValidacion (JSONB)
				if (reglas != null && !reglas.isNull()) {
					String errMsg = reglas.has("errorMessage") ? reglas.get("errorMessage").asText() : null;
					if (errMsg == null || errMsg.trim().isEmpty()) {
						errMsg = "El valor del campo '" + campo.getEtiqueta() + "' no cumple con las reglas de validación.";
					}

					// minLength
					if (reglas.has("minLength")) {
						int minLen = reglas.get("minLength").asInt();
						if (valorStr.length() < minLen) {
							throw new BadRequestException(errMsg);
						}
					}

					// maxLength
					if (reglas.has("maxLength")) {
						int maxLen = reglas.get("maxLength").asInt();
						if (valorStr.length() > maxLen) {
							throw new BadRequestException(errMsg);
						}
					}

					// pattern (regex)
					if (reglas.has("pattern")) {
						String patternStr = reglas.get("pattern").asText();
						try {
							if (!java.util.regex.Pattern.matches(patternStr, valorStr)) {
								throw new BadRequestException(errMsg);
							}
						} catch (java.util.regex.PatternSyntaxException e) {
							// Ignorar si el patrón regex está mal formado en BD
						}
					}

					// dataSource COUNTRIES: validar contra catálogo ISO 3166-1
					if (reglas.has("dataSource") && "COUNTRIES".equals(reglas.get("dataSource").asText())) {
						if (!catalogoService.esPaisValido(valorStr)) {
							throw new BadRequestException("El valor '" + valorStr + "' no es un país válido para '" + campo.getEtiqueta() + "'.");
						}
					}
				}

				// 4. EMAIL: formato básico
				if (tipo == TipoCampoEnum.EMAIL && !valorStr.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
					throw new BadRequestException("El valor del campo '" + campo.getEtiqueta() + "' no es un correo electrónico válido.");
				}

				// 5. DATE: fecha parseable; fechaNacimiento no puede ser futura
				if (tipo == TipoCampoEnum.DATE) {
					try {
						String fechaStr = valorStr.contains("T") ? valorStr.split("T")[0] : valorStr;
						java.time.LocalDate fecha = java.time.LocalDate.parse(fechaStr);
						if ("fechaNacimiento".equals(llave) && fecha.isAfter(java.time.LocalDate.now())) {
							throw new BadRequestException("La fecha de nacimiento no puede ser futura.");
						}
					} catch (java.time.format.DateTimeParseException e) {
						throw new BadRequestException("El valor del campo '" + campo.getEtiqueta() + "' no es una fecha válida.");
					}
				}
			}
		}
	}

	/**
	 * Valida el par (tipoDocumento, nroDocumento) contra el catálogo de tipos de documento.
	 * La data de un campo compuesto DOCUMENTO vive en esas dos llaves del mapa dinámico.
	 */
	private void validarDocumento(java.util.Map<String, Object> respuestas, String etiqueta) {
		Object tipoDocRaw = respuestas.get("tipoDocumento");
		if (tipoDocRaw == null || tipoDocRaw.toString().trim().isEmpty()) {
			throw new BadRequestException("Debe seleccionar un tipo de documento.");
		}
		java.util.Optional<CatalogoService.TipoDocumento> reglaOpt = catalogoService.tipoDocumentoPorCodigo(tipoDocRaw.toString());
		if (reglaOpt.isEmpty()) {
			throw new BadRequestException("El tipo de documento seleccionado no es válido.");
		}
		Object nroRaw = respuestas.get("nroDocumento");
		if (nroRaw == null || nroRaw.toString().trim().isEmpty()) {
			throw new BadRequestException("El número de documento es obligatorio.");
		}
		CatalogoService.TipoDocumento cfg = reglaOpt.get();
		String nro = nroRaw.toString().trim();
		if (cfg.patron() != null && !nro.matches(cfg.patron())) {
			throw new BadRequestException(cfg.mensajeError() != null ? cfg.mensajeError() : "El número de documento no es válido.");
		}
	}

	// ==========================================================
	// Admin: Listar todos los participantes
	// ==========================================================
	public List<ParticipanteAdminDTO> listarTodos() {
		CustomUserDetails usuarioActual = securityHelper.getCurrentUser();
		if (usuarioActual == null) {
			throw new BadRequestException("Usuario no autenticado");
		}

		return participantRepository.findAll()
				.stream()
				.map(ParticipanteAdminDTO::new)
				.toList();
	}

	// ==========================================================
	// Admin: Listar participantes sin grupo asignado
	// Incluye TODOS los participantes cuyo grupo_id es NULL
	// El tenant/schema correcto ya es seleccionado por el filtro
	// X-Tenant-ID del request (via TenantContext).
	// ==========================================================
	public List<ParticipanteSinGrupoDTO> listarSinGrupo() {
		return participantRepository.findByGrupoIsNull()
				.stream()
				.filter(p -> p.getEstadoGeneral() == com.goodNews.genesis.shared.enums.EstadoGeneralEnum.CONFIRMADO || 
				             p.getEstadoGeneral() == com.goodNews.genesis.shared.enums.EstadoGeneralEnum.COMPLETADO)
				.map(ParticipanteSinGrupoDTO::new)
				.toList();
	}

	// ==========================================================
	// REGISTRO PÚBLICO: El participante se registra a sí mismo
	// (sin token, sin validación de sesión)
	// ==========================================================
	public ParticipanteResponseDTO registrarParticipante(ParticipanteRegistroDTO dto) {
		validarRespuestasDinamicas(dto.respuestasDinamicas());

		String nroDoc = (String) dto.respuestasDinamicas().get("nroDocumento");
		// Fast-fail: evita el intento de insert si el doc ya existe (optimización)
		if (nroDoc != null && participantRepository.existsByNroDocumento(nroDoc)) {
			throw new BadRequestException("El participante con este documento ya está registrado.");
		}

		try {
			return guardarParticipante(dto);
		} catch (DataIntegrityViolationException e) {
			// Defensa real: el índice único de BD atrapará inserciones concurrentes
			throw new BadRequestException("El participante con este documento ya está registrado.");
		}
	}

	// ==========================================================
	// REGISTRO ADMIN: Un usuario crea un participante desde el panel administrativo
	// (requiere token de autenticación válido)
	// ==========================================================
	public ParticipanteResponseDTO registrarParticipanteDesdeAdmin(ParticipanteRegistroDTO dto) {
		validarRespuestasDinamicas(dto.respuestasDinamicas());

		CustomUserDetails usuarioActual = securityHelper.getCurrentUser();
		if (usuarioActual == null) {
			throw new BadRequestException("Usuario no autenticado");
		}

		String nroDoc = (String) dto.respuestasDinamicas().get("nroDocumento");
		// Fast-fail: evita el intento de insert si el doc ya existe
		if (nroDoc != null && participantRepository.existsByNroDocumento(nroDoc)) {
			throw new BadRequestException("El participante con este documento ya está registrado.");
		}

		try {
			return guardarParticipante(dto);
		} catch (DataIntegrityViolationException e) {
			// Defensa real: el índice único de BD atrapará inserciones concurrentes
			throw new BadRequestException("El participante con este documento ya está registrado.");
		}
	}


	// ==========================================================
	// Lógica compartida de guardado (usada por ambos registros)
	// ==========================================================
	private ParticipanteResponseDTO guardarParticipante(ParticipanteRegistroDTO dto) {

		ParticipantsEntity participante = new ParticipantsEntity();
		participante.setRespuestasDinamicas(dto.respuestasDinamicas());

		participante = participantRepository.save(participante);

		// Obtener el evento correspondiente al tenant actual
		String tenantId = TenantContext.getCurrentTenant();
		UUID eventoId = null;
		if (tenantId != null && !tenantId.equals(TenantContext.DEFAULT_TENANT)) {
			EventoEntity evento = eventoRepository.findByTenantId(tenantId).orElse(null);
			if (evento != null) {
				eventoId = evento.getId();
				estadoGeneralService.recalcular(participante, evento);
				participante = participantRepository.save(participante);
			}
		}

		// Publicar evento para que otros módulos (Viajes, Pagos) reaccionen
		applicationEventPublisher.publishEvent(
			new com.goodNews.genesis.shared.events.ParticipanteRegistradoEvent(this, participante.getId(), dto, eventoId)
		);

		// El correo de registro se envía mediante un listener @TransactionalEventListener
		// (AFTER_COMMIT) en RegistroCorreoEventListener para desacoplarlo de la transacción DB.
		// De ese modo, si el SMTP demora o falla, la transacción no se revierte.

		return new ParticipanteResponseDTO(participante);
	}



	// ==========================================================
	// Métodos de Viaje (Delegados a ViajeService)
	// ==========================================================
	public VerificacionResponseDTO verificarCodigoViaje(VerificarViajeDTO dto) {
		return viajeService.verificarCodigoViaje(dto);
	}

	public ActualizarViajeDTO actualizarViajeParticipante(ActualizarViajeDTO dto, UUID id) {
		return viajeService.actualizarViajeParticipante(dto, id);
	}

}


