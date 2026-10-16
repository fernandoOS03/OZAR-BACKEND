package com.goodNews.genesis.modulos.notificaciones.services;

import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.notificaciones.dtos.PlantillaNotificacionRequestDTO;
import com.goodNews.genesis.modulos.notificaciones.dtos.PlantillaNotificacionResponseDTO;
import com.goodNews.genesis.modulos.notificaciones.entities.PlantillaNotificacionEntity;
import com.goodNews.genesis.modulos.notificaciones.model.NotificacionContexto;
import com.goodNews.genesis.modulos.notificaciones.repositories.PlantillaNotificacionRepository;
import com.goodNews.genesis.modulos.notificaciones.services.canales.EmailNotificacionSender;
import com.goodNews.genesis.modulos.notificaciones.services.canales.NotificacionCanalSender;
import com.goodNews.genesis.modulos.notificaciones.services.canales.WhatsAppNotificacionSender;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.shared.enums.CanalNotificacionEnum;
import com.goodNews.genesis.shared.enums.TipoDisparadorEnum;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@Transactional
public class PlantillaNotificacionService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final PlantillaNotificacionRepository plantillaRepository;
    private final Map<CanalNotificacionEnum, NotificacionCanalSender> canalSenders;

    @Value("${frontend.url.registro.viaje:}")
    private String urlActualizacion;

    @Value("${frontend.url.boleto:}")
    private String urlBoleto;

    @Autowired
    public PlantillaNotificacionService(
            PlantillaNotificacionRepository plantillaRepository,
            List<NotificacionCanalSender> senders) {
        this.plantillaRepository = plantillaRepository;
        this.canalSenders = (senders != null)
                ? senders.stream().collect(Collectors.toMap(NotificacionCanalSender::getCanal, Function.identity()))
                : new HashMap<>();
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

    private void mapearDesdeDTO(PlantillaNotificacionRequestDTO dto, PlantillaNotificacionEntity entity) {
        entity.setTipoDisparador(dto.getTipoDisparador());
        entity.setCanalNotificacion(dto.getCanalNotificacion() != null ? dto.getCanalNotificacion() : CanalNotificacionEnum.EMAIL);
        entity.setActiva(dto.getActiva() != null ? dto.getActiva() : true);
        entity.setAsunto(dto.getAsunto());
        entity.setCuerpo(dto.getCuerpo());
        entity.setIncluirResumen(dto.getIncluirResumen() != null ? dto.getIncluirResumen() : false);
        entity.setIncluirPautas(dto.getIncluirPautas() != null ? dto.getIncluirPautas() : false);
        entity.setTextoPautas(dto.getTextoPautas());
        entity.setAdjuntarBoleto(dto.getAdjuntarBoleto() != null ? dto.getAdjuntarBoleto() : false);
        entity.setIncluirEnlaceBoleto(dto.getIncluirEnlaceBoleto() != null ? dto.getIncluirEnlaceBoleto() : true);
    }

    public String previewConEjemplo(UUID id) {
        PlantillaNotificacionEntity plantilla = plantillaRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Plantilla de notificación no encontrada con id: " + id));

        Map<String, String> vars = new HashMap<>();
        vars.put("nombre_participante", "Juan Carlos");
        vars.put("apellidos_participante", "García López");
        vars.put("nombre_completo", "Juan Carlos García López");
        vars.put("email_participante", "juan.garcia@ejemplo.com");
        vars.put("telefono_participante", "+51999888777");
        vars.put("nro_documento", "12345678");
        vars.put("tipo_documento", "DNI");
        vars.put("codigo_viaje", "AB3C7");
        vars.put("fecha_registro", "04/08/2026 09:30");
        vars.put("pais", "Perú");
        vars.put("nombre_evento", "Evento de Ejemplo 2026");
        vars.put("url_actualizacion", (urlActualizacion != null && !urlActualizacion.isBlank()) ? urlActualizacion : "https://app.ozar.com/viaje");
        vars.put("enlace_boleto", (urlBoleto != null && !urlBoleto.isBlank()) ? urlBoleto : "https://app.ozar.com/boletos/preview/ejemplo-uuid");

        NotificacionCanalSender sender = canalSenders.get(plantilla.getCanalNotificacion());
        if (sender instanceof EmailNotificacionSender emailSender) {
            String cuerpoEnsamblado = emailSender.ensamblarCuerpoHtml(plantilla, vars, null);
            return emailSender.reemplazarPlaceholders(cuerpoEnsamblado, vars);
        } else if (sender instanceof WhatsAppNotificacionSender waSender) {
            String textoEnsamblado = waSender.ensamblarTextoWhatsApp(plantilla, vars);
            return waSender.reemplazarPlaceholders(textoEnsamblado, vars);
        }

        return plantilla.getCuerpo() != null ? plantilla.getCuerpo() : "";
    }

    public void resolverYEnviar(TipoDisparadorEnum tipo,
                                ParticipantsEntity participante,
                                EventoEntity evento) {

        if (participante == null) {
            log.warn("[Notificaciones] Participante no provisto para el disparador '{}'.", tipo);
            return;
        }

        List<PlantillaNotificacionEntity> plantillas = plantillaRepository.findByTipoDisparador(tipo)
                .stream()
                .filter(p -> Boolean.TRUE.equals(p.getActiva()))
                .toList();

        if (plantillas.isEmpty()) {
            log.info("[Notificaciones] No existen plantillas activas para el disparador '{}'.", tipo);
            return;
        }

        Map<String, String> variables = construirVariables(participante, evento);

        for (PlantillaNotificacionEntity plantilla : plantillas) {
            CanalNotificacionEnum canal = plantilla.getCanalNotificacion() != null
                    ? plantilla.getCanalNotificacion()
                    : CanalNotificacionEnum.EMAIL;

            NotificacionCanalSender sender = canalSenders.get(canal);
            if (sender == null) {
                log.warn("[Notificaciones] No se encontró sender para el canal '{}'. Notificación '{}' omitida.",
                        canal, tipo);
                continue;
            }

            NotificacionContexto contexto = NotificacionContexto.builder()
                    .participante(participante)
                    .evento(evento)
                    .tipoDisparador(tipo)
                    .plantilla(plantilla)
                    .variables(variables)
                    .build();

            try {
                sender.enviar(contexto);
                log.info("[Notificaciones] Notificación enviada vía {} para disparador '{}' a participante {}",
                        canal, tipo, participante.getId());
            } catch (Exception e) {
                log.error("[Notificaciones] Error al enviar notificación vía {} para disparador '{}' a participante {}: {}",
                        canal, tipo, participante.getId(), e.getMessage(), e);
            }
        }
    }

    public Map<String, String> construirVariables(ParticipantsEntity participante, EventoEntity evento) {
        Map<String, String> vars = new HashMap<>();

        vars.put("nombre_participante", safe(participante.getNombres()));
        vars.put("apellidos_participante", safe(participante.getApellidos()));
        vars.put("nombre_completo", safe(participante.getNombreCompleto()));
        vars.put("email_participante", safe(participante.getEmail()));
        vars.put("telefono_participante", safe(participante.getTelefono()));
        vars.put("nro_documento", safe(participante.getIdentificador()));
        vars.put("tipo_documento", safe(participante.getTipoDocumento()));
        vars.put("pais", safe(participante.getPais()));

        boolean requiereViajes = evento == null || evento.isRequiereViajes();
        vars.put("codigo_viaje", requiereViajes ? safe(participante.getCodigoViaje()) : "");

        String urlFinal = urlActualizacion;
        if (evento != null && evento.getSlug() != null && urlActualizacion != null && !urlActualizacion.contains("?")) {
            urlFinal = urlActualizacion + "?evento=" + evento.getSlug();
        }
        vars.put("url_actualizacion", requiereViajes && urlFinal != null ? urlFinal : "");

        vars.put("fecha_registro", participante.getFechaRegistro() != null
                ? participante.getFechaRegistro().format(DATE_FMT)
                : "—");

        vars.put("nombre_evento", evento != null ? safe(evento.getNombre()) : "el evento");

        if (evento != null && evento.isRequiereBoletos()) {
            String boletoLink = (urlBoleto != null && !urlBoleto.isBlank())
                    ? urlBoleto + "/" + participante.getId()
                    : "/api/v1/boletos/preview/" + participante.getId();
            vars.put("enlace_boleto", boletoLink);
        }

        return vars;
    }

    private String safe(String val) {
        return val != null ? val : "";
    }
}
