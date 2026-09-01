package com.goodNews.genesis.modulos.correos.services;

import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.modulos.correos.dtos.PlantillaCorreoRequestDTO;
import com.goodNews.genesis.modulos.correos.dtos.PlantillaCorreoResponseDTO;
import com.goodNews.genesis.modulos.correos.entities.PlantillaCorreoEntity;
import com.goodNews.genesis.shared.enums.TipoDisparadorEnum;
import com.goodNews.genesis.modulos.correos.repositories.PlantillaCorreoRepository;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.shared.services.EmailService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Servicio central del Módulo de Correos.
 *
 * <p><b>Responsabilidades:</b>
 * <ol>
 *   <li>CRUD de {@link PlantillaCorreoEntity} por disparador.</li>
 *   <li>Resolución y envío de correo: obtiene la plantilla activa, construye el mapa de
 *       variables del participante, reemplaza placeholders {@code {{variable}}} y delega
 *       el envío a {@link EmailService}.</li>
 *   <li>Endpoint de preview: reemplaza placeholders con datos de ejemplo.</li>
 * </ol>
 *
 * <p><b>Placeholders disponibles:</b>
 * <ul>
 *   <li>{@code {{nombre_participante}}}</li>
 *   <li>{@code {{apellidos_participante}}}</li>
 *   <li>{@code {{email_participante}}}</li>
 *   <li>{@code {{nro_documento}}}</li>
 *   <li>{@code {{codigo_viaje}}}</li>
 *   <li>{@code {{fecha_registro}}}</li>
 *   <li>{@code {{pais}}}</li>
 *   <li>{@code {{nombre_evento}}}</li>
 *   <li>{@code {{url_actualizacion}}}</li>
 * </ul>
 */
@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class PlantillaCorreoService {

    private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile("\\{\\{(\\w+)\\}\\}");
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final PlantillaCorreoRepository plantillaCorreoRepository;
    private final EmailService emailService;

    @Value("${frontend.url.registro.viaje}")
    private String urlActualizacion;

    // ==========================================================
    // CRUD
    // ==========================================================

    public List<PlantillaCorreoResponseDTO> listarTodas() {
        return plantillaCorreoRepository.findAll()
                .stream()
                .map(PlantillaCorreoResponseDTO::new)
                .toList();
    }

    public PlantillaCorreoResponseDTO obtenerPorId(UUID id) {
        return plantillaCorreoRepository.findById(id)
                .map(PlantillaCorreoResponseDTO::new)
                .orElseThrow(() -> new ResourceNotFoundException("Plantilla de correo no encontrada con id: " + id));
    }

    public PlantillaCorreoResponseDTO crear(PlantillaCorreoRequestDTO dto) {
        PlantillaCorreoEntity entity = new PlantillaCorreoEntity();
        mapearDesdeDTO(dto, entity);
        return new PlantillaCorreoResponseDTO(plantillaCorreoRepository.save(entity));
    }

    public PlantillaCorreoResponseDTO actualizar(UUID id, PlantillaCorreoRequestDTO dto) {
        PlantillaCorreoEntity entity = plantillaCorreoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Plantilla de correo no encontrada con id: " + id));
        mapearDesdeDTO(dto, entity);
        return new PlantillaCorreoResponseDTO(plantillaCorreoRepository.save(entity));
    }

    private void mapearDesdeDTO(PlantillaCorreoRequestDTO dto, PlantillaCorreoEntity entity) {
        entity.setTipoDisparador(dto.getTipoDisparador());
        entity.setActiva(dto.getActiva() != null ? dto.getActiva() : true);
        entity.setAsunto(dto.getAsunto());
        entity.setCuerpoHtml(dto.getCuerpoHtml());
        entity.setIncluirResumen(dto.getIncluirResumen() != null ? dto.getIncluirResumen() : false);
        entity.setIncluirPautas(dto.getIncluirPautas() != null ? dto.getIncluirPautas() : false);
        entity.setTextoPautas(dto.getTextoPautas());
    }

    // ==========================================================
    // Preview con datos de ejemplo
    // ==========================================================

    /**
     * Retorna el HTML de una plantilla con los placeholders reemplazados por
     * datos de ejemplo. Útil para la vista previa en el panel de administrador.
     */
    public String previewConEjemplo(UUID id) {
        PlantillaCorreoEntity plantilla = plantillaCorreoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Plantilla no encontrada: " + id));

        Map<String, String> vars = new HashMap<>();
        vars.put("nombre_participante", "Juan Carlos");
        vars.put("apellidos_participante", "García López");
        vars.put("email_participante", "juan.garcia@ejemplo.com");
        vars.put("nro_documento", "12345678");
        vars.put("codigo_viaje", "AB3C7");
        vars.put("fecha_registro", "04/08/2026 09:30");
        vars.put("pais", "Perú");
        vars.put("nombre_evento", "Evento de Ejemplo 2026");
        vars.put("url_actualizacion", urlActualizacion);

        String cuerpoFinal = ensamblarCuerpo(plantilla, vars, null);
        return reemplazarPlaceholders(cuerpoFinal, vars);
    }

    // ==========================================================
    // Resolución y envío real
    // ==========================================================

    /**
     * Busca la plantilla activa para el {@code tipoDisparador} indicado,
     * construye el mapa de variables desde el {@code participante} y el {@code evento},
     * reemplaza los placeholders y envía el correo vía {@link EmailService}.
     *
     * <p>Si no existe plantilla para ese disparador, o está inactiva,
     * el correo <b>no se envía</b> y se registra un log de advertencia.</p>
     *
     * @param tipoDisparador el tipo de acción que activa el correo
     * @param participante   entidad del participante destinatario
     * @param evento         entidad del evento (puede ser null en contextos sin evento)
     */
    public void resolverYEnviar(TipoDisparadorEnum tipoDisparador,
                                ParticipantsEntity participante,
                                EventoEntity evento) {

        String email = participante.getEmail();
        if (email == null || email.isBlank()) {
            log.warn("[Correos] Participante {} no tiene email. Correo '{}' no enviado.",
                    participante.getId(), tipoDisparador);
            return;
        }

        PlantillaCorreoEntity plantilla = plantillaCorreoRepository
                .findByTipoDisparador(tipoDisparador)
                .orElse(null);

        if (plantilla == null) {
            log.warn("[Correos] No existe plantilla para el disparador '{}'. Correo no enviado.", tipoDisparador);
            return;
        }

        if (Boolean.FALSE.equals(plantilla.getActiva())) {
            log.info("[Correos] Plantilla '{}' está desactivada. Correo no enviado.", tipoDisparador);
            return;
        }

        Map<String, String> vars = construirVariables(participante, evento);

        String asuntoFinal  = reemplazarPlaceholders(plantilla.getAsunto(), vars);
        String cuerpoFinal  = ensamblarCuerpo(plantilla, vars, evento);
        String htmlFinal    = reemplazarPlaceholders(cuerpoFinal, vars);

        emailService.sendEmail(email, asuntoFinal, htmlFinal);
        log.info("[Correos] Correo '{}' enviado a {} (participante {})",
                tipoDisparador, email, participante.getId());
    }

    // ==========================================================
    // Helpers privados
    // ==========================================================

    /**
     * Construye el mapa de variables reemplazables a partir del participante y el evento.
     */
    private Map<String, String> construirVariables(ParticipantsEntity participante, EventoEntity evento) {
        Map<String, String> vars = new HashMap<>();

        vars.put("nombre_participante",    safe(participante.getNombres()));
        vars.put("apellidos_participante", safe(participante.getApellidos()));
        vars.put("email_participante",     safe(participante.getEmail()));
        vars.put("nro_documento",          safe(participante.getIdentificador()));
        vars.put("pais",                   safe(participante.getPais()));

        boolean requiereViajes = evento == null || evento.isRequiereViajes();
        vars.put("codigo_viaje",           requiereViajes ? safe(participante.getCodigoViaje()) : "");
        vars.put("url_actualizacion",      requiereViajes ? urlActualizacion : "");

        vars.put("fecha_registro", participante.getFechaRegistro() != null
                ? participante.getFechaRegistro().format(DATE_FMT)
                : "—");

        vars.put("nombre_evento", evento != null ? safe(evento.getNombre()) : "el evento");

        return vars;
    }

    /**
     * Ensambla el cuerpo HTML final: agrega el bloque de resumen y/o pautas
     * según la configuración de la plantilla.
     */
    private String ensamblarCuerpo(PlantillaCorreoEntity plantilla, Map<String, String> vars, EventoEntity evento) {
        StringBuilder sb = new StringBuilder(plantilla.getCuerpoHtml());

        if (Boolean.TRUE.equals(plantilla.getIncluirResumen())) {
            String bloqueResumen = construirBloqueResumen(vars, evento);
            sb.append(bloqueResumen);
        }

        if (Boolean.TRUE.equals(plantilla.getIncluirPautas())
                && plantilla.getTextoPautas() != null
                && !plantilla.getTextoPautas().isBlank()) {

            sb.append("<hr style='margin:24px 0;border:none;border-top:1px solid #ddd;'/>");
            sb.append("<h3 style='color:#1a1a2e;'>Pautas de asistencia</h3>");
            sb.append(plantilla.getTextoPautas());
        }

        return sb.toString();
    }

    /**
     * Construye el bloque de resumen de registro dinámicamente, omitiendo la fila de viaje
     * si el evento o el usuario no requieren viajes.
     */
    private String construirBloqueResumen(Map<String, String> vars, EventoEntity evento) {
        boolean requiereViajes = evento == null || evento.isRequiereViajes();

        StringBuilder sb = new StringBuilder();
        sb.append("<hr style='margin:24px 0;border:none;border-top:1px solid #ddd;'/>");
        sb.append("<h3 style='color:#1a1a2e;'>Resumen de tu registro</h3>");
        sb.append("<table style='width:100%;font-family:Arial,sans-serif;font-size:0.9em;'>");
        sb.append("<tr><td><b>Nombre:</b></td><td>").append(vars.getOrDefault("nombre_participante", "")).append(" ").append(vars.getOrDefault("apellidos_participante", "")).append("</td></tr>");
        sb.append("<tr><td><b>Documento:</b></td><td>").append(vars.getOrDefault("nro_documento", "")).append("</td></tr>");
        sb.append("<tr><td><b>País:</b></td><td>").append(vars.getOrDefault("pais", "")).append("</td></tr>");
        if (requiereViajes && vars.containsKey("codigo_viaje") && !vars.get("codigo_viaje").isBlank()) {
            sb.append("<tr><td><b>Código de viaje:</b></td><td>").append(vars.get("codigo_viaje")).append("</td></tr>");
        }
        sb.append("<tr><td><b>Fecha de registro:</b></td><td>").append(vars.getOrDefault("fecha_registro", "")).append("</td></tr>");
        sb.append("</table>");
        return sb.toString();
    }

    /**
     * Reemplaza todos los {@code {{placeholder}}} en el texto usando el mapa de variables.
     * Los placeholders sin correspondencia en el mapa se dejan vacíos.
     */
    private String reemplazarPlaceholders(String texto, Map<String, String> vars) {
        if (texto == null) return "";
        Matcher matcher = PLACEHOLDER_PATTERN.matcher(texto);
        StringBuilder resultado = new StringBuilder();
        while (matcher.find()) {
            String clave = matcher.group(1); // el nombre sin {{ }}
            String valor = vars.getOrDefault(clave, "");
            matcher.appendReplacement(resultado, Matcher.quoteReplacement(valor));
        }
        matcher.appendTail(resultado);
        return resultado.toString();
    }

    /** Retorna el valor o cadena vacía si es null. */
    private String safe(String val) {
        return val != null ? val : "";
    }
}
