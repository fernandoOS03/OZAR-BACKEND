package com.zendov.modulos.notificaciones.services;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import org.owasp.html.HtmlPolicyBuilder;
import org.owasp.html.PolicyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.notificaciones.dtos.PlantillaNotificacionRequestDTO;
import com.zendov.modulos.notificaciones.dtos.PlantillaNotificacionResponseDTO;
import com.zendov.modulos.notificaciones.entities.PlantillaNotificacionEntity;
import com.zendov.modulos.notificaciones.repositories.PlantillaNotificacionRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.shared.enums.CanalNotificacionEnum;
import com.zendov.shared.enums.TipoDisparadorEnum;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class PlantillaNotificacionService {

    /**
     * Patrón estricto para CSS en atributos style en línea:
     * Solo permite propiedades y valores CSS alfanuméricos seguros y bloquea
     * vectores de inyección como url(), expression(), javascript: o @import.
     */
    private static final Pattern CSS_SAFE = Pattern.compile(
            "^(?:(?!url|expression|javascript|@import)[a-zA-Z0-9\\s\\-_:;%#.,!\"'()\\\\])+$",
            Pattern.CASE_INSENSITIVE
    );

    /**
     * Política de sanitización HTML basada en lista blanca estricta (OWASP HTML Sanitizer - M-04).
     * Reemplaza listas negras basadas en expresiones regulares para evitar evasiones de XSS.
     */
    private static final PolicyFactory POLICY = new HtmlPolicyBuilder()
            .allowElements(
                    "p", "br", "b", "i", "u", "strong", "em", "ul", "ol", "li",
                    "h1", "h2", "h3", "h4", "h5", "h6",
                    "a", "img",
                    "table", "tbody", "thead", "tfoot", "tr", "td", "th",
                    "span", "div", "hr"
            )
            .allowAttributes("href").onElements("a").allowUrlProtocols("https", "mailto")
            .allowAttributes("src", "alt", "width", "height").onElements("img").allowUrlProtocols("https")
            .allowAttributes("border", "cellpadding", "cellspacing", "align", "valign", "width", "height")
                    .onElements("table", "tr", "td", "th")
            .allowAttributes("style").matching(CSS_SAFE).globally()
            .requireRelNofollowOnLinks()
            .toFactory();

    private final PlantillaNotificacionRepository plantillaRepository;
    private final NotificacionDispatcherService notificacionDispatcherService;

    @Autowired
    public PlantillaNotificacionService(
            PlantillaNotificacionRepository plantillaRepository,
            @Autowired(required = false) NotificacionDispatcherService notificacionDispatcherService) {
        this.plantillaRepository = plantillaRepository;
        this.notificacionDispatcherService = notificacionDispatcherService;
    }
    @Transactional(readOnly = true)
    public List<PlantillaNotificacionResponseDTO> listarTodas() {
        return plantillaRepository.findAll()
                .stream()
                .map(PlantillaNotificacionResponseDTO::new)
                .toList();
    }
    @Transactional(readOnly = true)
    public List<PlantillaNotificacionResponseDTO> listarPorCanal(CanalNotificacionEnum canal) {
        return plantillaRepository.findByCanalNotificacion(canal)
                .stream()
                .map(PlantillaNotificacionResponseDTO::new)
                .toList();
    }
    @Transactional(readOnly = true)
    public List<PlantillaNotificacionResponseDTO> listarPorDisparador(TipoDisparadorEnum tipo) {
        return plantillaRepository.findByTipoDisparador(tipo)
                .stream()
                .map(PlantillaNotificacionResponseDTO::new)
                .toList();
    }
    @Transactional(readOnly = true)
    public PlantillaNotificacionResponseDTO obtenerPorId(UUID id) {
        return plantillaRepository.findById(id)
                .map(PlantillaNotificacionResponseDTO::new)
                .orElseThrow(() -> new ResourceNotFoundException("Plantilla de notificación no encontrada con id: " + id));
    }

    /**
     * Sanitiza el cuerpo HTML utilizando la política segura de OWASP Java HTML Sanitizer (M-04).
     */
    public String sanitizarCuerpoHtml(String html) {
        if (html == null) {
            return null;
        }
        String sanitized = POLICY.sanitize(html);
        // OWASP Sanitizer inserta comentarios HTML entre llaves dobles {<!-- -->{ para mitigar CSTI en SPAs.
        // En plantillas de correos, los placeholders del backend {{variable}} son esenciales para la interpolación,
        // por lo que preservamos la sintaxis estándar de placeholders.
        return sanitized.replace("{<!-- -->{", "{{").replace("}<!-- -->}", "}}");
    }
    @Transactional
    public PlantillaNotificacionResponseDTO crear(PlantillaNotificacionRequestDTO dto) {
        PlantillaNotificacionEntity entity = new PlantillaNotificacionEntity();
        mapearDesdeDTO(dto, entity);
        return new PlantillaNotificacionResponseDTO(plantillaRepository.save(entity));
    }
    @Transactional
    public PlantillaNotificacionResponseDTO actualizar(UUID id, PlantillaNotificacionRequestDTO dto) {
        PlantillaNotificacionEntity entity = plantillaRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Plantilla de notificación no encontrada con id: " + id));
        mapearDesdeDTO(dto, entity);
        return new PlantillaNotificacionResponseDTO(plantillaRepository.save(entity));
    }
    @Transactional
    public void eliminar(UUID id) {
        if (!plantillaRepository.existsById(id)) {
            throw new ResourceNotFoundException("Plantilla de notificación no encontrada con id: " + id);
        }
        plantillaRepository.deleteById(id);
    }

    /**
     * Retorna el HTML para previsualización sanitizado para mitigar stored XSS (M-04).
     */
    @Transactional(readOnly = true)
    public String previewConEjemplo(UUID id) {
        PlantillaNotificacionEntity plantilla = plantillaRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Plantilla de notificación no encontrada con id: " + id));
        String cuerpo = plantilla.getCuerpo() != null ? plantilla.getCuerpo() : "";
        return sanitizarCuerpoHtml(cuerpo);
    }

    private void mapearDesdeDTO(PlantillaNotificacionRequestDTO dto, PlantillaNotificacionEntity entity) {
        entity.setTipoDisparador(dto.getTipoDisparador());
        entity.setCanalNotificacion(
                dto.getCanalNotificacion() != null ? dto.getCanalNotificacion() : CanalNotificacionEnum.EMAIL);
        entity.setActiva(dto.getActiva() != null ? dto.getActiva() : true);
        entity.setAsunto(dto.getAsunto());

        String rawCuerpo = dto.getCuerpoHtml() != null ? dto.getCuerpoHtml() : dto.getCuerpo();
        entity.setCuerpo(sanitizarCuerpoHtml(rawCuerpo));
        entity.setAdjuntarBoleto(dto.getAdjuntarBoleto() != null ? dto.getAdjuntarBoleto() : false);
    }

    public void resolverYEnviar(TipoDisparadorEnum tipo,
            ParticipantsEntity participante,
            EventoEntity evento) {
        if (participante == null) {
            log.warn("[Notificaciones] Participante no provisto para el disparador '{}'.", tipo);
            return;
        }

        if (notificacionDispatcherService != null) {
            notificacionDispatcherService.despacharIndividual(participante, evento, tipo);
        } else {
            log.warn("[Notificaciones] NotificacionDispatcherService no disponible para procesar disparador '{}'.", tipo);
        }
    }
}
