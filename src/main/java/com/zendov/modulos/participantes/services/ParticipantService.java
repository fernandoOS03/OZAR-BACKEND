package com.zendov.modulos.participantes.services;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.math.BigDecimal;
import java.net.URI;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import com.fasterxml.jackson.databind.JsonNode;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.multitenancy.TenantMigrationService;
import com.zendov.core.security.SecurityHelper;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.formularios.entities.FormularioCampoEntity;
import com.zendov.modulos.formularios.enums.TipoCampoEnum;
import com.zendov.modulos.formularios.repositories.FormularioCampoRepository;
import com.zendov.modulos.formularios.services.FormularioCampoService;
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
import com.zendov.shared.utils.TimeBoundedCharSequence;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;

import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;

@Service
@Transactional
@RequiredArgsConstructor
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

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	private FormularioCampoService formularioCampoService;

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	private com.zendov.core.security.guards.TenantOwnershipGuard tenantOwnershipGuard;

	@org.springframework.beans.factory.annotation.Autowired(required = false)
	private com.zendov.modulos.reportes.services.ReportesService reportesService;

	private void invalidarCacheReportes(UUID eventoId) {
		if (reportesService != null && eventoId != null) {
			try {
				reportesService.invalidarCacheEvento(eventoId);
			} catch (Exception ignored) {
			}
		}
	}

	private void assertOwnership() {
		String currentTenant = TenantContext.getCurrentTenant();
		if (tenantOwnershipGuard != null && currentTenant != null && !TenantContext.DEFAULT_TENANT.equalsIgnoreCase(currentTenant)) {
			tenantOwnershipGuard.assertCurrentUserOwnsTenant(currentTenant);
		}
	}

	private void validarRespuestasDinamicas(Map<String, Object> respuestas) {
		if (respuestas == null) {
			return;
		}
		if (respuestas.size() > MAX_CAMPOS_RESPUESTA) {
			throw new BadRequestException("El número de respuestas dinámicas (" + respuestas.size()
					+ ") excede el límite permitido de " + MAX_CAMPOS_RESPUESTA + " campos.");
		}
		validarEstructuraYLongitud(respuestas, 0);

		List<FormularioCampoEntity> campos = (formularioCampoService != null)
				? formularioCampoService.listarCamposEntidad()
				: formularioCampoRepository.findAllByOrderByOrdenAsc();

		Map<String, FormularioCampoEntity> camposLookup = new HashMap<>();
		java.util.Set<String> llavesPermitidas = new java.util.HashSet<>();
		for (FormularioCampoEntity campo : campos) {
			if (campo.getLlave() != null) {
				llavesPermitidas.add(campo.getLlave());
				llavesPermitidas.add(campo.getLlave() + "_adicional");
				camposLookup.put(campo.getLlave().trim().toLowerCase(Locale.ROOT), campo);
			}
			if (campo.getId() != null) {
				camposLookup.put(campo.getId().toString().trim().toLowerCase(Locale.ROOT), campo);
			}
		}
		// Documento compuesto: estos valores se envían junto al campo DOCUMENTO.
		llavesPermitidas.add("tipoDocumento");
		llavesPermitidas.add("nroDocumento");
		for (String llave : respuestas.keySet()) {
			if (!llavesPermitidas.contains(llave)) {
				throw new BadRequestException("La respuesta contiene un campo desconocido: '" + llave + "'.");
			}
		}

		for (FormularioCampoEntity campo : campos) {
			String llave = campo.getLlave();

			// 1. Evaluar si el campo está activo/visible según sus reglas condicionales (O(1) por campo)
			if (!esCampoVisible(campo, respuestas, camposLookup)) {
				// Si no es visible, eliminamos cualquier dato residual y no validamos obligatoriedad
				try {
					respuestas.remove(llave);
					respuestas.remove(llave + "_adicional");
				} catch (UnsupportedOperationException ignored) {
				}
				continue;
			}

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
			if (valor != null && tipo == TipoCampoEnum.FILE) {
				validarUrlArchivo(valor, campo.getEtiqueta());
			}
			if (valor != null && tipo == TipoCampoEnum.NUMBER) {
				try {
					if (!(valor instanceof Number) && !(valor instanceof String)) throw new NumberFormatException();
					new BigDecimal(valor.toString().trim());
				} catch (NumberFormatException ex) {
					throw new BadRequestException("El valor del campo '" + campo.getEtiqueta() + "' debe ser numérico.");
				}
			}

			if (tipo == TipoCampoEnum.DATE_RANGE) {
				validarRangoFecha(valor, campo);
				continue;
			}

			if (campo.getRequerido()) {
				if (valor == null || valor.toString().trim().isEmpty()) {
					throw new BadRequestException("El campo '" + campo.getEtiqueta() + "' es obligatorio.");
				}
			}

			if (valor != null && !valor.toString().trim().isEmpty()) {
				String valorStr = valor.toString();

				boolean esDataSourceCountries = reglas != null && reglas.has("dataSource")
						&& "COUNTRIES".equalsIgnoreCase(reglas.get("dataSource").asText());

				if (!esDataSourceCountries && (tipo == TipoCampoEnum.SELECT || tipo == TipoCampoEnum.RADIO)) {
					List<String> opciones = extraerOpcionesValidas(campo.getOpciones());
					if (!opciones.isEmpty()) {
						String valorNorm = normalizarTexto(valorStr);
						boolean opcionValida = opciones.stream().anyMatch(op -> normalizarTexto(op).equals(valorNorm));
						if (!opcionValida) {
							throw new BadRequestException("El valor '" + valorStr + "' no es una opción válida para '"
									+ campo.getEtiqueta() + "'.");
						}
					}
				} else if (tipo == TipoCampoEnum.CHECKBOX) {
					List<String> opciones = extraerOpcionesValidas(campo.getOpciones());
					if (!opciones.isEmpty()) {
						if (valor instanceof Collection) {
							Collection<?> col = (Collection<?>) valor;
							for (Object item : col) {
								if (item != null) {
									String itemNorm = normalizarTexto(item.toString());
									if (opciones.stream().noneMatch(op -> normalizarTexto(op).equals(itemNorm))) {
										throw new BadRequestException("El valor '" + item
												+ "' no es una opción válida para '" + campo.getEtiqueta() + "'.");
									}
								}
							}
						} else {
							String valorNorm = normalizarTexto(valorStr);
							boolean opcionValida = opciones.stream()
									.anyMatch(op -> normalizarTexto(op).equals(valorNorm));
							if (!opcionValida) {
								throw new BadRequestException("El valor '" + valorStr
										+ "' no es una opción válida para '" + campo.getEtiqueta() + "'.");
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
						errMsg = "El valor del campo '" + campo.getEtiqueta()
								+ "' no cumple con las reglas de validación.";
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
						if (valorStr.length() > 500) {
							throw new BadRequestException("La longitud del valor para el campo '" + campo.getEtiqueta()
									+ "' excede el máximo permitido para validación regex (500 caracteres).");
						}
						try {
							Pattern compiledPattern = Pattern.compile(patternStr);
							Matcher matcher = compiledPattern.matcher(new TimeBoundedCharSequence(valorStr, 50));
							if (!matcher.matches()) {
								throw new BadRequestException(errMsg);
							}
						} catch (PatternSyntaxException e) {
							throw new BadRequestException("Regla de validación regex inválida para el campo '"
									+ campo.getEtiqueta() + "': " + e.getMessage());
						} catch (TimeBoundedCharSequence.RegexTimeoutException e) {
							throw new BadRequestException("Tiempo de evaluación regex excedido para el campo '"
									+ campo.getEtiqueta() + "'.");
						}
					}

					if (reglas.has("dataSource") && "COUNTRIES".equalsIgnoreCase(reglas.get("dataSource").asText())) {
						if (!catalogoService.esPaisValido(valorStr)) {
							throw new BadRequestException("El valor '" + valorStr + "' no es un país válido para '"
									+ campo.getEtiqueta() + "'.");
						}
					}
				}

				if (tipo == TipoCampoEnum.EMAIL && !EMAIL_PATTERN.matcher(new TimeBoundedCharSequence(valorStr, 50)).matches()) {
					throw new BadRequestException(
							"El valor del campo '" + campo.getEtiqueta() + "' no es un correo electrónico válido.");
				}

				if (tipo == TipoCampoEnum.DATE) {
					try {
						String fechaStr = valorStr.contains("T") ? valorStr.split("T")[0] : valorStr;
						LocalDate fecha = LocalDate.parse(fechaStr);
						if ("fechaNacimiento".equals(llave) && fecha.isAfter(LocalDate.now())) {
							throw new BadRequestException("La fecha de nacimiento no puede ser futura.");
						}
					} catch (DateTimeParseException e) {
						throw new BadRequestException(
								"El valor del campo '" + campo.getEtiqueta() + "' no es una fecha válida.");
					}
				}

				if (tipo == TipoCampoEnum.DATETIME) {
					try {
						if (valorStr.contains("T")) {
							LocalDateTime.parse(valorStr);
						} else {
							LocalDate.parse(valorStr);
						}
					} catch (DateTimeParseException e) {
						throw new BadRequestException(
								"El valor del campo '" + campo.getEtiqueta() + "' no es una fecha y hora válida.");
					}
				}
			}

			if (reglas != null && reglas.has("configuracionCondicion")) {
				JsonNode cfg = reglas.get("configuracionCondicion");
				boolean condicionAplica = false;
				boolean subRequerido = false;

				if (valor != null && !valor.toString().trim().isEmpty()) {
					String valorStr = valor.toString();

					if (cfg.has("condicionesPorOpcion") && cfg.get("condicionesPorOpcion").isObject()) {
						JsonNode porOpcion = cfg.get("condicionesPorOpcion");
						for (var it = porOpcion.fieldNames(); it.hasNext(); ) {
							String nombreOp = it.next();
							if (normalizarTexto(nombreOp).equals(normalizarTexto(valorStr))) {
								JsonNode reglaOp = porOpcion.get(nombreOp);
								String tipoR = reglaOp.hasNonNull("tipoRespuesta") ? reglaOp.get("tipoRespuesta").asText() : "text";
								if (!"none".equalsIgnoreCase(tipoR)) {
									condicionAplica = true;
									subRequerido = reglaOp.has("requerido") && reglaOp.get("requerido").asBoolean();
								}
								break;
							}
						}
					} else if (cfg.has("valoresActivadores") && cfg.get("valoresActivadores").isArray()) {
						String tipoR = cfg.hasNonNull("tipoRespuesta") ? cfg.get("tipoRespuesta").asText() : "text";
						if (!"none".equalsIgnoreCase(tipoR)) {
							for (JsonNode va : cfg.get("valoresActivadores")) {
								if (normalizarTexto(va.asText()).equals(normalizarTexto(valorStr))) {
									condicionAplica = true;
									break;
								}
							}
						}
					}
				}

				String llaveAdicional = llave + "_adicional";
				if (!condicionAplica) {
					try {
						respuestas.remove(llaveAdicional);
					} catch (UnsupportedOperationException ignored) {
					}
				} else if (subRequerido) {
					Object valAdicional = respuestas.get(llaveAdicional);
					if (valAdicional == null || valAdicional.toString().trim().isEmpty()) {
						throw new BadRequestException("La respuesta adicional para '" + campo.getEtiqueta() + "' es obligatoria.");
					}
				}
			}
		}
	}

	private void validarEstructuraYLongitud(Object obj, int profundidadActual) {
		if (profundidadActual > MAX_PROFUNDIDAD) {
			throw new BadRequestException("La profundidad del payload de respuestas excede el límite permitido de "
					+ MAX_PROFUNDIDAD + " niveles.");
		}
		if (obj instanceof String s) {
			if (s.length() > MAX_LONGITUD_STRING) {
				throw new BadRequestException("El valor de un campo excede la longitud máxima de "
						+ MAX_LONGITUD_STRING + " caracteres.");
			}
		} else if (obj instanceof Map<?, ?> map) {
			if (map.size() > MAX_CAMPOS_RESPUESTA) {
				throw new BadRequestException("Un objeto anidado excede el límite de "
						+ MAX_CAMPOS_RESPUESTA + " elementos.");
			}
			for (Map.Entry<?, ?> entry : map.entrySet()) {
				if (entry.getKey() instanceof String k && k.length() > 200) {
					throw new BadRequestException("La clave del campo excede el límite de 200 caracteres.");
				}
				validarEstructuraYLongitud(entry.getValue(), profundidadActual + 1);
			}
		} else if (obj instanceof Collection<?> col) {
			if (col.size() > MAX_CAMPOS_RESPUESTA) {
				throw new BadRequestException("Una colección excede el límite de "
						+ MAX_CAMPOS_RESPUESTA + " elementos.");
			}
			for (Object item : col) {
				validarEstructuraYLongitud(item, profundidadActual + 1);
			}
		}
	}

	private void validarRangoFecha(Object valor, FormularioCampoEntity campo) {
		if (campo.getRequerido() && valor == null) {
			throw new BadRequestException("El campo '" + campo.getEtiqueta() + "' es obligatorio.");
		}
		if (valor == null) {
			return;
		}
		if (!(valor instanceof Map<?, ?> mapa)) {
			throw new BadRequestException("El valor del campo '" + campo.getEtiqueta() + "' debe ser un rango de fechas válido.");
		}
		Object inicioObj = mapa.get("inicio");
		Object finObj = mapa.get("fin");
		String inicioStr = inicioObj != null ? inicioObj.toString().trim() : "";
		String finStr = finObj != null ? finObj.toString().trim() : "";

		if (campo.getRequerido() && (inicioStr.isEmpty() || finStr.isEmpty())) {
			throw new BadRequestException("El campo '" + campo.getEtiqueta() + "' es obligatorio.");
		}
		if (inicioStr.isEmpty() && finStr.isEmpty()) {
			return;
		}
		if (inicioStr.isEmpty() || finStr.isEmpty()) {
			throw new BadRequestException("Debe ingresar tanto la fecha de inicio como la fecha de fin para '" + campo.getEtiqueta() + "'.");
		}

		try {
			if (inicioStr.contains("T") || finStr.contains("T")) {
				LocalDateTime inicio = LocalDateTime.parse(inicioStr);
				LocalDateTime fin = LocalDateTime.parse(finStr);
				if (inicio.isAfter(fin)) {
					throw new BadRequestException("La fecha de fin no puede ser anterior a la de inicio para '" + campo.getEtiqueta() + "'.");
				}
			} else {
				LocalDate inicio = LocalDate.parse(inicioStr);
				LocalDate fin = LocalDate.parse(finStr);
				if (inicio.isAfter(fin)) {
					throw new BadRequestException("La fecha de fin no puede ser anterior a la de inicio para '" + campo.getEtiqueta() + "'.");
				}
			}
		} catch (DateTimeParseException e) {
			throw new BadRequestException("El valor del campo '" + campo.getEtiqueta() + "' contiene una fecha no válida.");
		}
	}

	private void validarUrlArchivo(Object valor, String etiqueta) {
		if (!(valor instanceof String url)) {
			throw new BadRequestException("El archivo del campo '" + etiqueta + "' no es válido.");
		}
		try {
			URI uri = URI.create(url.trim());
			String host = uri.getHost();
			String hostR2 = storagePublicUrl == null || storagePublicUrl.isBlank()
					? null : URI.create(storagePublicUrl).getHost();
			boolean proveedorPermitido = "res.cloudinary.com".equalsIgnoreCase(host)
					|| (hostR2 != null && hostR2.equalsIgnoreCase(host));
			if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getUserInfo() != null || !proveedorPermitido) {
				throw new BadRequestException("El archivo del campo '" + etiqueta + "' debe tener una URL segura.");
			}
		} catch (IllegalArgumentException ex) {
			throw new BadRequestException("El archivo del campo '" + etiqueta + "' debe tener una URL válida.");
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
					if (col.isTextual())
						lista.add(col.asText());
					else if (col.hasNonNull("value"))
						lista.add(col.get("value").asText());
				}
			}
			if (opcionesNode.has("columns") && opcionesNode.get("columns").isArray()) {
				for (JsonNode col : opcionesNode.get("columns")) {
					if (col.isTextual())
						lista.add(col.asText());
					else if (col.hasNonNull("value"))
						lista.add(col.get("value").asText());
				}
			}
		}
		return lista;
	}

	private void validarDocumento(Map<String, Object> respuestas, String etiqueta) {
		Object tipoDocRaw = respuestas.get("tipoDocumento");
		if (tipoDocRaw == null) {
			throw new BadRequestException("Debe seleccionar un tipo de documento.");
		}
		if (!(tipoDocRaw instanceof String tipoDocStr)) {
			throw new BadRequestException("tipoDocumento debe ser texto");
		}
		if (tipoDocStr.trim().isEmpty()) {
			throw new BadRequestException("Debe seleccionar un tipo de documento.");
		}
		Optional<CatalogoService.TipoDocumento> reglaOpt = catalogoService
				.tipoDocumentoPorCodigo(tipoDocStr);
		if (reglaOpt.isEmpty()) {
			throw new BadRequestException("El tipo de documento seleccionado no es válido.");
		}
		Object nroRaw = respuestas.get("nroDocumento");
		if (nroRaw == null) {
			throw new BadRequestException("El número de documento es obligatorio.");
		}
		if (!(nroRaw instanceof String nroDocStr)) {
			throw new BadRequestException("nroDocumento debe ser texto");
		}
		if (nroDocStr.trim().isEmpty()) {
			throw new BadRequestException("El número de documento es obligatorio.");
		}
		CatalogoService.TipoDocumento cfg = reglaOpt.get();
		String nro = nroDocStr.trim();
		if (cfg.patron() != null) {
			try {
				Pattern pattern = Pattern.compile(cfg.patron());
				Matcher matcher = pattern.matcher(new TimeBoundedCharSequence(nro, 50));
				if (!matcher.matches()) {
					throw new BadRequestException(
							cfg.mensajeError() != null ? cfg.mensajeError() : "El número de documento no es válido.");
				}
			} catch (TimeBoundedCharSequence.RegexTimeoutException e) {
				throw new BadRequestException("El número de documento no es válido.");
			}
		}
	}

	private boolean esCampoVisible(FormularioCampoEntity campo, Map<String, Object> respuestas) {
		return esCampoVisible(campo, respuestas, (Map<String, FormularioCampoEntity>) null);
	}

	private boolean esCampoVisible(FormularioCampoEntity campo, Map<String, Object> respuestas,
			Map<String, FormularioCampoEntity> camposLookup) {
		JsonNode reglas = campo.getReglasValidacion();
		if (reglas == null || reglas.isNull()) {
			return true;
		}

		JsonNode condicion = reglas.get("condicion");
		if (condicion == null || condicion.isNull()) {
			condicion = reglas.get("condition");
		}

		String campoPadre = null;
		String operador = "EQUALS";
		String valorEsperado = "";

		if (condicion != null && !condicion.isNull()) {
			if (condicion.hasNonNull("campoPadreLlave")) {
				campoPadre = condicion.get("campoPadreLlave").asText();
			} else if (condicion.hasNonNull("parentFieldKey")) {
				campoPadre = condicion.get("parentFieldKey").asText();
			}

			if (condicion.hasNonNull("operador")) {
				operador = condicion.get("operador").asText();
			} else if (condicion.hasNonNull("operator")) {
				operador = condicion.get("operator").asText();
			}

			if (condicion.hasNonNull("valorEsperado")) {
				valorEsperado = condicion.get("valorEsperado").asText();
			} else if (condicion.hasNonNull("expectedValue")) {
				valorEsperado = condicion.get("expectedValue").asText();
			}
		} else if (reglas.hasNonNull("dependsOn")) {
			campoPadre = reglas.get("dependsOn").asText();
			if (reglas.hasNonNull("triggerValue")) {
				valorEsperado = reglas.get("triggerValue").asText();
			}
		}

		if (campoPadre == null || campoPadre.isBlank()) {
			return true;
		}

		Object valorPadre = respuestas.get(campoPadre);
		if (valorPadre == null && camposLookup != null) {
			FormularioCampoEntity c = camposLookup.get(campoPadre.trim().toLowerCase(Locale.ROOT));
			if (c != null && c.getLlave() != null) {
				valorPadre = respuestas.get(c.getLlave());
			}
		}

		if (valorPadre == null || valorPadre.toString().trim().isEmpty()) {
			return false;
		}

		return evaluarCondicion(operador, valorPadre, valorEsperado, condicion);
	}

	// Sobrecarga de compatibilidad para tests que pasan lista de campos
	private boolean esCampoVisible(FormularioCampoEntity campo, Map<String, Object> respuestas,
			List<FormularioCampoEntity> campos) {
		if (campos == null) {
			return esCampoVisible(campo, respuestas, (Map<String, FormularioCampoEntity>) null);
		}
		Map<String, FormularioCampoEntity> lookup = new HashMap<>();
		for (FormularioCampoEntity c : campos) {
			if (c.getLlave() != null) {
				lookup.put(c.getLlave().trim().toLowerCase(Locale.ROOT), c);
			}
			if (c.getId() != null) {
				lookup.put(c.getId().toString().trim().toLowerCase(Locale.ROOT), c);
			}
		}
		return esCampoVisible(campo, respuestas, lookup);
	}

	private boolean evaluarCondicion(String operador, Object valorPadre, String valorEsperado, JsonNode condicion) {
		String op = operador != null ? operador.trim().toUpperCase() : "EQUALS";
		String esperadoNorm = normalizarTexto(valorEsperado);

		switch (op) {
			case "EQUALS":
			case "EQUAL":
			case "EQ":
				return matchEquals(valorPadre, esperadoNorm);

			case "NOT_EQUALS":
			case "NOT_EQUAL":
			case "NEQ":
				return !matchEquals(valorPadre, esperadoNorm);

			case "CONTAINS":
				return matchContains(valorPadre, esperadoNorm);

			case "NOT_CONTAINS":
				return !matchContains(valorPadre, esperadoNorm);

			case "IN":
				return matchIn(valorPadre, esperadoNorm, condicion);

			case "NOT_IN":
				return !matchIn(valorPadre, esperadoNorm, condicion);

			default:
				return matchEquals(valorPadre, esperadoNorm);
		}
	}

	private boolean matchEquals(Object valorPadre, String esperadoNorm) {
		if (valorPadre == null)
			return false;
		if (valorPadre instanceof Collection<?> col) {
			return col.stream().anyMatch(item -> item != null && normalizarTexto(item.toString()).equals(esperadoNorm));
		}
		String padreNorm = normalizarTexto(valorPadre.toString());
		return padreNorm.equals(esperadoNorm);
	}

	private boolean matchContains(Object valorPadre, String esperadoNorm) {
		if (valorPadre == null)
			return false;
		if (valorPadre instanceof Collection<?> col) {
			return col.stream()
					.anyMatch(item -> item != null && normalizarTexto(item.toString()).contains(esperadoNorm));
		}
		return normalizarTexto(valorPadre.toString()).contains(esperadoNorm);
	}

	private boolean matchIn(Object valorPadre, String esperadoNorm, JsonNode condicion) {
		if (valorPadre == null)
			return false;
		String padreNorm = normalizarTexto(valorPadre.toString());

		JsonNode valoresArray = condicion.get("valoresEsperados");
		if (valoresArray == null || !valoresArray.isArray()) {
			valoresArray = condicion.get("expectedValues");
		}
		if (valoresArray != null && valoresArray.isArray()) {
			for (JsonNode item : valoresArray) {
				if (item != null && normalizarTexto(item.asText()).equals(padreNorm)) {
					return true;
				}
			}
			return false;
		}

		if (!esperadoNorm.isEmpty()) {
			String[] split = esperadoNorm.split(",");
			for (String part : split) {
				if (normalizarTexto(part).equals(padreNorm)) {
					return true;
				}
			}
		}
		return false;
	}

	private String normalizarTexto(String str) {
		if (str == null)
			return "";
		return Normalizer.normalize(str.trim(), Normalizer.Form.NFD)
				.replaceAll("\\p{M}", "")
				.toLowerCase();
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
		List<ParticipantsEntity> participantes = participantRepository.findAllWithRelations();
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
		Map<String, Object> respuestas = dto.respuestasDinamicas() != null
				? new HashMap<>(dto.respuestasDinamicas())
				: new HashMap<>();

		validarRespuestasDinamicas(respuestas);

		if (Boolean.TRUE.equals(dto.origenAdmin()) && securityHelper.getCurrentUser() == null) {
			throw new BadRequestException("Usuario no autenticado");
		}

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
			throw new BadRequestException("El participante con este documento ya está registrado.");
		}
	}

	private ParticipanteResponseDTO guardarParticipante(ParticipanteRegistroDTO dto) {

		ParticipantsEntity participante = new ParticipantsEntity();
		participante.setRespuestasDinamicas(dto.respuestasDinamicas());

		participante = participantRepository.saveAndFlush(participante);

		String tenantId = TenantContext.getCurrentTenant();
		UUID eventoId = null;
		if (tenantId != null && !tenantId.equals(TenantContext.DEFAULT_TENANT)) {
			EventoEntity evento = eventoRepository.findByTenantId(tenantId).orElse(null);
			if (evento != null) {
				eventoId = evento.getId();
				participantStateContextService.recalcularEstado(participante, evento);
				participante = participantRepository.saveAndFlush(participante);
			}
		}

		applicationEventPublisher.publishEvent(
				new com.zendov.shared.events.ParticipanteRegistradoEvent(this, participante.getId(), dto,
						eventoId));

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
		if (eventoRepository.findByTenantId(tenantId).isEmpty()) {
			throw new BadRequestException("El tenant no corresponde a un evento válido");
		}

		ParticipantsEntity participante = participantRepository.findById(participanteId)
				.orElseThrow(() -> new ResourceNotFoundException("Participante no encontrado: " + participanteId));
		if (participante.getAccountPay() != null
				&& participante.getAccountPay().getTotalAbonado() != null
				&& participante.getAccountPay().getTotalAbonado().compareTo(BigDecimal.ZERO) > 0) {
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
		eventoRepository.findByTenantId(tenantId).ifPresent(ev -> invalidarCacheReportes(ev.getId()));
	}

}
