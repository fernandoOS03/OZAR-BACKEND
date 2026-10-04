package com.goodNews.genesis.modulos.participantes.services;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import com.fasterxml.jackson.databind.JsonNode;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import com.goodNews.genesis.core.exceptions.BadRequestException;
import com.goodNews.genesis.core.multitenancy.TenantContext;
import com.goodNews.genesis.core.multitenancy.TenantMigrationService;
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

import org.springframework.transaction.annotation.Transactional;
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
	private final TenantMigrationService tenantMigrationService;

	private void validarRespuestasDinamicas(Map<String, Object> respuestas) {
		List<FormularioCampoEntity> campos = formularioCampoRepository.findAllByOrderByOrdenAsc();
		
		for (FormularioCampoEntity campo : campos) {
			String llave = campo.getLlave();
			TipoCampoEnum tipo = campo.getTipo();
			JsonNode reglas = campo.getReglasValidacion();

			boolean esCampoDocumento = tipo == TipoCampoEnum.DOCUMENTO
					|| (reglas != null && reglas.has("dataSource")
						&& ("DOCUMENTO".equalsIgnoreCase(reglas.get("dataSource").asText())
							|| "TIPOS_DOCUMENTO".equalsIgnoreCase(reglas.get("dataSource").asText())
							|| "DOCUMENTOS".equalsIgnoreCase(reglas.get("dataSource").asText())));
			if (esCampoDocumento) {
				validarDocumento(respuestas, campo.getEtiqueta());
				continue;
			}

			Object valor = respuestas.get(llave);

			if (campo.getRequerido()) {
				if (valor == null || valor.toString().trim().isEmpty()) {
					throw new BadRequestException("El campo '" + campo.getEtiqueta() + "' es obligatorio.");
				}
			}

			if (valor != null && !valor.toString().trim().isEmpty()) {
				String valorStr = valor.toString();

				if (tipo == TipoCampoEnum.SELECT || tipo == TipoCampoEnum.RADIO) {
					List<String> opciones = extraerOpcionesValidas(campo.getOpciones());
					if (!opciones.isEmpty()) {
						boolean opcionValida = opciones.stream().anyMatch(op -> op.equalsIgnoreCase(valorStr));
						if (!opcionValida) {
							throw new BadRequestException("El valor '" + valorStr + "' no es una opción válida para '" + campo.getEtiqueta() + "'.");
						}
					}
				} else if (tipo == TipoCampoEnum.CHECKBOX) {
					List<String> opciones = extraerOpcionesValidas(campo.getOpciones());
					if (!opciones.isEmpty()) {
						if (valor instanceof Collection) {
							Collection<?> col = (Collection<?>) valor;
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

				if (reglas != null && !reglas.isNull()) {
					String errMsg = null;
					if (reglas.hasNonNull("errorMessage")) {
						errMsg = reglas.get("errorMessage").asText();
					} else if (reglas.hasNonNull("mensajeError")) {
						errMsg = reglas.get("mensajeError").asText();
					}
					if (errMsg == null || errMsg.trim().isEmpty()) {
						errMsg = "El valor del campo '" + campo.getEtiqueta() + "' no cumple con las reglas de validación.";
					}

					if (reglas.has("minLength")) {
						int minLen = reglas.get("minLength").asInt();
						if (valorStr.length() < minLen) {
							throw new BadRequestException(errMsg);
						}
					}

					if (reglas.has("maxLength")) {
						int maxLen = reglas.get("maxLength").asInt();
						if (valorStr.length() > maxLen) {
							throw new BadRequestException(errMsg);
						}
					}

					String patternStr = null;
					if (reglas.hasNonNull("pattern")) {
						patternStr = reglas.get("pattern").asText();
					} else if (reglas.hasNonNull("regex")) {
						patternStr = reglas.get("regex").asText();
					}
					if (patternStr != null && !patternStr.isBlank()) {
						try {
							if (!Pattern.matches(patternStr, valorStr)) {
								throw new BadRequestException(errMsg);
							}
						} catch (PatternSyntaxException e) {
						}
					}

					if (reglas.has("dataSource") && "COUNTRIES".equals(reglas.get("dataSource").asText())) {
						if (!catalogoService.esPaisValido(valorStr)) {
							throw new BadRequestException("El valor '" + valorStr + "' no es un país válido para '" + campo.getEtiqueta() + "'.");
						}
					}
				}

				if (tipo == TipoCampoEnum.EMAIL && !valorStr.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
					throw new BadRequestException("El valor del campo '" + campo.getEtiqueta() + "' no es un correo electrónico válido.");
				}

				if (tipo == TipoCampoEnum.DATE) {
					try {
						String fechaStr = valorStr.contains("T") ? valorStr.split("T")[0] : valorStr;
						LocalDate fecha = LocalDate.parse(fechaStr);
						if ("fechaNacimiento".equals(llave) && fecha.isAfter(LocalDate.now())) {
							throw new BadRequestException("La fecha de nacimiento no puede ser futura.");
						}
					} catch (DateTimeParseException e) {
						throw new BadRequestException("El valor del campo '" + campo.getEtiqueta() + "' no es una fecha válida.");
					}
				}
			}
		}
	}

	private List<String> extraerOpcionesValidas(JsonNode opcionesNode) {
		if (opcionesNode == null || opcionesNode.isNull() || opcionesNode.isEmpty()) {
			return List.of();
		}
		List<String> lista = new ArrayList<>();
		if (opcionesNode.isArray()) {
			for (JsonNode item : opcionesNode) {
				if (item.isTextual()) {
					lista.add(item.asText());
				} else if (item.isObject()) {
					if (item.hasNonNull("value")) {
						lista.add(item.get("value").asText());
					}
					if (item.hasNonNull("label")) {
						lista.add(item.get("label").asText());
					}
				}
			}
		} else if (opcionesNode.isObject()) {
			if (opcionesNode.has("columnas") && opcionesNode.get("columnas").isArray()) {
				for (JsonNode col : opcionesNode.get("columnas")) {
					if (col.isTextual()) lista.add(col.asText());
					else if (col.hasNonNull("value")) lista.add(col.get("value").asText());
				}
			}
			if (opcionesNode.has("columns") && opcionesNode.get("columns").isArray()) {
				for (JsonNode col : opcionesNode.get("columns")) {
					if (col.isTextual()) lista.add(col.asText());
					else if (col.hasNonNull("value")) lista.add(col.get("value").asText());
				}
			}
		}
		return lista;
	}

	private void validarDocumento(Map<String, Object> respuestas, String etiqueta) {
		Object tipoDocRaw = respuestas.get("tipoDocumento");
		if (tipoDocRaw == null || tipoDocRaw.toString().trim().isEmpty()) {
			throw new BadRequestException("Debe seleccionar un tipo de documento.");
		}
		Optional<CatalogoService.TipoDocumento> reglaOpt = catalogoService.tipoDocumentoPorCodigo(tipoDocRaw.toString());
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

	public List<ParticipanteAdminDTO> listarTodos() {
		return participantRepository.findAllWithRelations()
				.stream()
				.map(ParticipanteAdminDTO::new)
				.toList();
	}

	public List<ParticipanteSinGrupoDTO> listarSinGrupo() {
		return participantRepository.findByGrupoIsNullWithRelations()
				.stream()
				.filter(p -> p.getEstadoGeneral() == com.goodNews.genesis.shared.enums.EstadoGeneralEnum.CONFIRMADO ||
				             p.getEstadoGeneral() == com.goodNews.genesis.shared.enums.EstadoGeneralEnum.COMPLETADO)
				.map(ParticipanteSinGrupoDTO::new)
				.toList();
	}

	public List<ParticipanteAdminDTO> listarSinHabitacion() {
		return participantRepository.findByHabitacionIsNullWithRelations()
				.stream()
				.filter(p -> p.getEstadoGeneral() == com.goodNews.genesis.shared.enums.EstadoGeneralEnum.CONFIRMADO ||
				             p.getEstadoGeneral() == com.goodNews.genesis.shared.enums.EstadoGeneralEnum.COMPLETADO)
				.map(ParticipanteAdminDTO::new)
				.toList();
	}

	public ParticipanteResponseDTO registrarParticipante(ParticipanteRegistroDTO dto) {
		validarRespuestasDinamicas(dto.respuestasDinamicas());

		if (Boolean.TRUE.equals(dto.origenAdmin()) && securityHelper.getCurrentUser() == null) {
			throw new BadRequestException("Usuario no autenticado");
		}

		String nroDoc = (String) dto.respuestasDinamicas().get("nroDocumento");
		if (nroDoc != null && participantRepository.existsByNroDocumento(nroDoc)) {
			throw new BadRequestException("El participante con este documento ya está registrado.");
		}

		try {
			return guardarParticipante(dto);
		} catch (DataIntegrityViolationException e) {
			throw new BadRequestException("El participante con este documento ya está registrado.");
		}
	}

	private ParticipanteResponseDTO guardarParticipante(ParticipanteRegistroDTO dto) {

		ParticipantsEntity participante = new ParticipantsEntity();
		participante.setRespuestasDinamicas(dto.respuestasDinamicas());

		participante = participantRepository.save(participante);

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

		applicationEventPublisher.publishEvent(
			new com.goodNews.genesis.shared.events.ParticipanteRegistradoEvent(this, participante.getId(), dto, eventoId)
		);

		return new ParticipanteResponseDTO(participante);
	}

	public VerificacionResponseDTO verificarCodigoViaje(VerificarViajeDTO dto) {
		return viajeService.verificarCodigoViaje(dto);
	}

	public ActualizarViajeDTO actualizarViajeParticipante(ActualizarViajeDTO dto, UUID id) {
		return viajeService.actualizarViajeParticipante(dto, id);
	}

}