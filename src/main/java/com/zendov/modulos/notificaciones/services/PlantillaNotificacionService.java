package com.zendov.modulos.notificaciones.services;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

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
@Transactional
public class PlantillaNotificacionService {

    private static final List<Pattern> DANGEROUS_TAG_PATTERNS = List.of(
            Pattern.compile("<script[^>]*>.*?</script>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL),
            Pattern.compile("<iframe[^>]*>.*?</iframe>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL),
            Pattern.compile("<object[^>]*>.*?</object>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL),
            Pattern.compile("<embed[^>]*>.*?</embed>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL),
            Pattern.compile("<applet[^>]*>.*?</applet>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL),
            Pattern.compile("<(script|iframe|object|embed|applet)[^>]*/>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL),
            Pattern.compile("<(script|iframe|object|embed|applet)[^>]*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL)
    );

    private static final Pattern INLINE_EVENT_QUOTED = Pattern.compile(
            "\\bon\\w+\\s*=\\s*(['\"]).*?\\1",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private static final Pattern INLINE_EVENT_UNQUOTED = Pattern.compile(
            "\\bon\\w+\\s*=\\s*[^>\\s]+",
            Pattern.CASE_INSENSITIVE
    );

    private final PlantillaNotificacionRepository plantillaRepository;
    private final NotificacionDispatcherService notificacionDispatcherService;

    @Autowired
    public PlantillaNotificacionService(
            PlantillaNotificacionRepository plantillaRepository,
            @Autowired(required = false) NotificacionDispatcherService notificacionDispatcherService) {
        this.plantillaRepository = plantillaRepository;
        this.notificacionDispatcherService = notificacionDispatcherService;
    }

    public List<PlantillaNotificacionResponseDTO> listarTodas() {
        return plantillaRepository.findAll()
                .stream()
                .map(PlantillaNotificacionResponseDTO::new)
                .toList();
    }

    public List<PlantillaNotificacionResponseDTO> listarPorCanal(CanalNotificacionEnum canal) {
        return plantillaRepository.findByCanalNotificacion(canal)
                .stream()
                .map(PlantillaNotificacionResponseDTO::new)
                .toList();
    }

    public List<PlantillaNotificacionResponseDTO> listarPorDisparador(TipoDisparadorEnum tipo) {
        return plantillaRepository.findByTipoDisparador(tipo)
                .stream()
                .map(PlantillaNotificacionResponseDTO::new)
                .toList();
    }

    public PlantillaNotificacionResponseDTO obtenerPorId(UUID id) {
        return plantillaRepository.findById(id)
                .map(PlantillaNotificacionResponseDTO::new)
                .orElseThrow(() -> new ResourceNotFoundException("Plantilla de notificación no encontrada con id: " + id));
    }

    public String sanitizarCuerpoHtml(String html) {
        if (html == null) {
            return null;
        }
        String sanitized = html;
        for (Pattern pattern : DANGEROUS_TAG_PATTERNS) {
            sanitized = pattern.matcher(sanitized).replaceAll("");
        }
        sanitized = INLINE_EVENT_QUOTED.matcher(sanitized).replaceAll("");
        sanitized = INLINE_EVENT_UNQUOTED.matcher(sanitized).replaceAll("");
        return sanitized;
    }

    public PlantillaNotificacionResponseDTO crear(PlantillaNotificacionRequestDTO dto) {
        PlantillaNotificacionEntity entity = new PlantillaNotificacionEntity();
        mapearDesdeDTO(dto, entity);
        return new PlantillaNotificacionResponseDTO(plantillaRepository.save(entity));
    }

    public PlantillaNotificacionResponseDTO actualizar(UUID id, PlantillaNotificacionRequestDTO dto) {
        PlantillaNotificacionEntity entity = plantillaRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Plantilla de notificación no encontrada con id: " + id));
        mapearDesdeDTO(dto, entity);
        return new PlantillaNotificacionResponseDTO(plantillaRepository.save(entity));
    }

    public void eliminar(UUID id) {
        if (!plantillaRepository.existsById(id)) {
            throw new ResourceNotFoundException("Plantilla de notificación no encontrada con id: " + id);
        }
        plantillaRepository.deleteById(id);
    }

    public String previewConEjemplo(UUID id) {
        PlantillaNotificacionEntity plantilla = plantillaRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Plantilla de notificación no encontrada con id: " + id));
        return plantilla.getCuerpo() != null ? plantilla.getCuerpo() : "";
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
