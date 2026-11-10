package com.zendov.modulos.notificaciones.services;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;

import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.core.security.services.EventModuleCapabilityService;
import com.zendov.modulos.boletos.services.BoletoService;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.notificaciones.entities.LogNotificacionEntity;
import com.zendov.modulos.notificaciones.entities.PlantillaNotificacionEntity;
import com.zendov.modulos.notificaciones.enums.EstadoEnvioNotificacionEnum;
import com.zendov.modulos.notificaciones.model.MensajeNotificacion;
import com.zendov.modulos.notificaciones.repositories.LogNotificacionRepository;
import com.zendov.modulos.notificaciones.repositories.PlantillaNotificacionRepository;
import com.zendov.modulos.notificaciones.services.canales.NotificacionCanalSender;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.shared.enums.CanalNotificacionEnum;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.ModuloEnum;
import com.zendov.shared.enums.TipoDisparadorEnum;
import com.zendov.shared.utils.LogMasker;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class NotificacionDispatcherService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile("\\{\\{(\\w+)\\}\\}");

    private final PlantillaNotificacionRepository plantillaRepository;
    private final ParticipantRepository participantRepository;
    private final EventoRepository eventoRepository;
    private final EventModuleCapabilityService moduleCapabilityService;
    private final BoletoService boletoService;
    private final LogNotificacionRepository logNotificacionRepository;
    private final Map<CanalNotificacionEnum, NotificacionCanalSender> canalSenders;
    private final TenantRunner tenantRunner;

    private final String urlActualizacion;
    private final String urlBoleto;

    @Autowired
    public NotificacionDispatcherService(
            PlantillaNotificacionRepository plantillaRepository,
            ParticipantRepository participantRepository,
            EventoRepository eventoRepository,
            EventModuleCapabilityService moduleCapabilityService,
            BoletoService boletoService,
            LogNotificacionRepository logNotificacionRepository,
            List<NotificacionCanalSender> senders,
            @Autowired(required = false) TenantRunner tenantRunner,
            @Value("${frontend.url.registro.viaje:}") String urlActualizacion,
            @Value("${frontend.url.boleto:}") String urlBoleto) {
        this.plantillaRepository = plantillaRepository;
        this.participantRepository = participantRepository;
        this.eventoRepository = eventoRepository;
        this.moduleCapabilityService = moduleCapabilityService;
        this.boletoService = boletoService;
        this.logNotificacionRepository = logNotificacionRepository;
        this.tenantRunner = tenantRunner;
        this.urlActualizacion = urlActualizacion;
        this.urlBoleto = urlBoleto;
        this.canalSenders = (senders != null)
                ? senders.stream().collect(Collectors.toMap(NotificacionCanalSender::getCanal, Function.identity(), (a, b) -> a))
                : new HashMap<>();
    }

    public NotificacionDispatcherService(
            PlantillaNotificacionRepository plantillaRepository,
            ParticipantRepository participantRepository,
            EventoRepository eventoRepository,
            EventModuleCapabilityService moduleCapabilityService,
            BoletoService boletoService,
            LogNotificacionRepository logNotificacionRepository,
            List<NotificacionCanalSender> senders,
            String urlActualizacion,
            String urlBoleto) {
        this(plantillaRepository, participantRepository, eventoRepository, moduleCapabilityService,
                boletoService, logNotificacionRepository, senders, null, urlActualizacion, urlBoleto);
    }

    /**
     * M-03: Despacho individual desacoplado de transacciones de base de datos.
     * La lectura de la entidad del participante se realiza en una transacción corta de tenant,
     * liberando la conexión de BD antes de la generación de PDF y el envío HTTP externo a SES.
     */
    public void despacharIndividual(UUID participanteId, UUID eventoId, TipoDisparadorEnum disparador) {
        if (participanteId == null || eventoId == null || disparador == null) {
            log.warn("[Notificaciones] Parámetros insuficientes: participanteId={}, eventoId={}, disparador={}",
                    participanteId, eventoId, disparador);
            return;
        }

        EventoEntity evento = eventoRepository.findById(eventoId).orElse(null);
        if (evento == null) {
            log.warn("[Notificaciones] Evento {} no encontrado. Despacho cancelado.", eventoId);
            return;
        }

        String tenantId = evento.getTenantId();
        ParticipantsEntity participante;
        if (tenantRunner != null && tenantId != null && !tenantId.equals(TenantContext.getCurrentTenant())) {
            final AtomicReference<ParticipantsEntity> partRef = new AtomicReference<>();
            tenantRunner.runInTenantContext(tenantId, () -> {
                partRef.set(participantRepository.findById(participanteId).orElse(null));
            });
            participante = partRef.get();
        } else {
            participante = participantRepository.findById(participanteId).orElse(null);
        }

        if (participante == null) {
            log.warn("[Notificaciones] Participante {} no encontrado. Despacho cancelado.", participanteId);
            return;
        }

        String prevTenant = TenantContext.getCurrentTenant();
        if (tenantId != null && !tenantId.isBlank()) {
            TenantContext.setCurrentTenant(tenantId);
        }
        try {
            despacharIndividual(participante, evento, disparador);
        } finally {
            if (prevTenant != null) {
                TenantContext.setCurrentTenant(prevTenant);
            } else {
                TenantContext.clear();
            }
        }
    }

    public void despacharIndividual(ParticipantsEntity participante, EventoEntity evento, TipoDisparadorEnum disparador) {
        if (participante == null || evento == null || disparador == null) {
            log.warn("[Notificaciones] Entidad nula en despacharIndividual: participante={}, evento={}, disparador={}",
                    participante, evento, disparador);
            return;
        }

        boolean notificacionesEnabled = moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.NOTIFICACIONES)
                || moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.CORREOS);
        if (!notificacionesEnabled) {
            log.info("[Notificaciones] Módulo NOTIFICACIONES/CORREOS deshabilitado para evento {}. Despacho omitido.",
                    evento.getNombre());
            return;
        }

        CanalNotificacionEnum canal = CanalNotificacionEnum.EMAIL;
        Optional<PlantillaNotificacionEntity> optPlantilla = plantillaRepository
                .findByTipoDisparadorAndCanalNotificacion(disparador, canal);

        if (optPlantilla.isEmpty()) {
            log.info("[Notificaciones] Sin plantilla configurada para disparador '{}' y canal '{}'. Despacho omitido.",
                    disparador, canal);
            return;
        }

        PlantillaNotificacionEntity plantilla = optPlantilla.get();
        if (!Boolean.TRUE.equals(plantilla.getActiva())) {
            log.info("[Notificaciones] Plantilla para disparador '{}' y canal '{}' está inactiva. Despacho omitido.",
                    disparador, canal);
            return;
        }

        // Idempotencia: no enviar dos veces si ya se registró como ENVIADO
        if (logNotificacionRepository.existsByParticipanteIdAndTipoDisparadorAndCanalAndEstadoEnvio(
                participante.getId(), disparador, canal, EstadoEnvioNotificacionEnum.ENVIADO)) {
            log.info("[Notificaciones] Notificación '{}' vía {} ya enviada previamente a participante {}. Omitiendo por idempotencia.",
                    disparador, canal, participante.getId());
            return;
        }

        Map<String, String> vars = construirVariables(participante, evento);

        // CERO TEXTOS HARDCODEADOS: Se utiliza exclusivamente el asunto y cuerpo_html provistos por el frontend
        String cuerpoBase = plantilla.getCuerpo() != null ? plantilla.getCuerpo() : "";
        String cuerpoHtmlFinal = reemplazarPlaceholders(cuerpoBase, vars);
        String asuntoFinal = reemplazarPlaceholders(plantilla.getAsunto() != null ? plantilla.getAsunto() : "", vars);

        boolean eventoBoletosActivo = evento != null
                && moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.BOLETOS);

        boolean disparadorBoleto = (disparador == TipoDisparadorEnum.CONFIRMACION_FINAL
                || disparador == TipoDisparadorEnum.ENTREGA_BOLETO);

        boolean debeAdjuntarBoleto = Boolean.TRUE.equals(plantilla.getAdjuntarBoleto())
                || (disparadorBoleto && eventoBoletosActivo);

        MensajeNotificacion.ArchivoAdjunto adjunto = null;
        if (debeAdjuntarBoleto && eventoBoletosActivo) {
            try {
                byte[] pdfBytes = boletoService.generarPdfParticipante(participante.getId());
                if (pdfBytes != null && pdfBytes.length > 0) {
                    String doc = participante.getIdentificador() != null && !participante.getIdentificador().isBlank()
                            ? participante.getIdentificador()
                            : participante.getId().toString();
                    String nombreArchivo = "boleto-" + doc + ".pdf";
                    adjunto = new MensajeNotificacion.ArchivoAdjunto(nombreArchivo, pdfBytes, "application/pdf");
                }
            } catch (Exception ex) {
                log.error("[Notificaciones] Falló la generación de PDF de boleto para participante {}: {}. Continuando sin adjunto.",
                        participante.getId(), ex.getMessage(), ex);
            }
        }

        String email = participante.getEmail();
        if (email == null || email.isBlank()) {
            log.warn("[Notificaciones] Participante {} no tiene email registrado. Notificación '{}' omitida.",
                    participante.getId(), disparador);
            return;
        }

        MensajeNotificacion mensaje = new MensajeNotificacion(
                canal,
                email.trim(),
                asuntoFinal,
                cuerpoHtmlFinal,
                adjunto
        );

        LogNotificacionEntity logEntity = logNotificacionRepository
                .findByParticipanteIdAndTipoDisparadorAndCanal(participante.getId(), disparador, canal)
                .orElseGet(() -> LogNotificacionEntity.builder()
                        .participanteId(participante.getId())
                        .tipoDisparador(disparador)
                        .canal(canal)
                        .intentos(0)
                        .build());

        logEntity.setDestinatario(email.trim());
        logEntity.setIntentos(logEntity.getIntentos() + 1);
        logEntity.setEstadoEnvio(EstadoEnvioNotificacionEnum.PENDIENTE);
        logEntity = logNotificacionRepository.save(logEntity);

        NotificacionCanalSender sender = canalSenders.get(canal);
        if (sender == null) {
            String errorMsg = "No se encontró sender configurado para el canal " + canal;
            log.error("[Notificaciones] {}", errorMsg);
            logEntity.setEstadoEnvio(EstadoEnvioNotificacionEnum.FALLIDO);
            logEntity.setErrorDetalle(errorMsg);
            logNotificacionRepository.save(logEntity);
            return;
        }

        try {
            sender.enviar(mensaje);
            logEntity.setEstadoEnvio(EstadoEnvioNotificacionEnum.ENVIADO);
            logEntity.setSentAt(LocalDateTime.now());
            logEntity.setErrorDetalle(null);
            logNotificacionRepository.save(logEntity);
            log.info("[Notificaciones] Notificación '{}' enviada con éxito vía {} a {} (participante {})",
                    disparador, canal, LogMasker.maskEmail(email), participante.getId());
        } catch (Exception e) {
            logEntity.setEstadoEnvio(EstadoEnvioNotificacionEnum.FALLIDO);
            logEntity.setErrorDetalle(e.getMessage());
            logNotificacionRepository.save(logEntity);
            log.error("[Notificaciones] Error al enviar notificación '{}' vía {} a {}: {}",
                    disparador, canal, LogMasker.maskEmail(email), e.getMessage(), e);
        }
    }

    /**
     * M-03: Despacho en lote sin retener conexiones transaccionales durante la iteración completa.
     * Obtiene los participantes en una lectura corta y ejecuta cada despacho individualmente fuera de tx.
     */
    public int despacharLote(UUID eventoId, TipoDisparadorEnum disparador, EstadoGeneralEnum filtroEstado) {
        if (eventoId == null || disparador == null) {
            log.warn("[Notificaciones] Parámetros insuficientes para despacharLote: eventoId={}, disparador={}",
                    eventoId, disparador);
            return 0;
        }

        EventoEntity evento = eventoRepository.findById(eventoId).orElse(null);
        if (evento == null) {
            log.warn("[Notificaciones] Evento {} no encontrado para despacho en lote.", eventoId);
            return 0;
        }

        boolean notificacionesEnabled = moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.NOTIFICACIONES)
                || moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.CORREOS);
        if (!notificacionesEnabled) {
            log.info("[Notificaciones] Módulo NOTIFICACIONES/CORREOS deshabilitado para evento {}. Despacho en lote omitido.",
                    evento.getNombre());
            return 0;
        }

        List<ParticipantsEntity> participantes;
        String tenantId = evento.getTenantId();
        if (tenantRunner != null && tenantId != null && !tenantId.equals(TenantContext.getCurrentTenant())) {
            final AtomicReference<List<ParticipantsEntity>> partsRef = new AtomicReference<>();
            tenantRunner.runInTenantContext(tenantId, () -> {
                List<ParticipantsEntity> list = (filtroEstado != null)
                        ? participantRepository.findByEstadoGeneral(filtroEstado)
                        : participantRepository.findAll();
                partsRef.set(list);
            });
            participantes = partsRef.get();
        } else {
            participantes = (filtroEstado != null)
                    ? participantRepository.findByEstadoGeneral(filtroEstado)
                    : participantRepository.findAll();
        }

        if (participantes == null || participantes.isEmpty()) {
            return 0;
        }

        String prevTenant = TenantContext.getCurrentTenant();
        if (tenantId != null && !tenantId.isBlank()) {
            TenantContext.setCurrentTenant(tenantId);
        }
        try {
            int procesados = 0;
            for (ParticipantsEntity participante : participantes) {
                try {
                    despacharIndividual(participante, evento, disparador);
                    procesados++;
                } catch (Exception e) {
                    log.error("[Notificaciones] Error en lote despachando a participante {}: {}",
                            participante.getId(), e.getMessage(), e);
                }
            }
            return procesados;
        } finally {
            if (prevTenant != null) {
                TenantContext.setCurrentTenant(prevTenant);
            } else {
                TenantContext.clear();
            }
        }
    }

    public Map<String, String> construirVariables(ParticipantsEntity participante, EventoEntity evento) {
        Map<String, String> vars = new HashMap<>();

        // Variables canónicas
        String nombres = escape(participante.getNombres());
        String apellidos = escape(participante.getApellidos());
        String nombreEvento = evento != null ? escape(evento.getNombre()) : "";
        boolean requiereViajes = evento != null && moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.VIAJES);
        String codigoViaje = requiereViajes ? escape(participante.getCodigoViaje()) : "";
        String estadoGeneral = participante.getEstadoGeneral() != null ? escape(participante.getEstadoGeneral().name()) : "";

        String hotel = (participante.getHabitacion() != null && participante.getHabitacion().getHotel() != null)
                ? escape(participante.getHabitacion().getHotel().getNombre())
                : "";
        String habitacion = participante.getHabitacion() != null ? escape(participante.getHabitacion().getNumero()) : "";
        String grupo = participante.getGrupo() != null ? escape(participante.getGrupo().getNombre()) : "";

        vars.put("nombres", nombres);
        vars.put("apellidos", apellidos);
        vars.put("nombre_evento", nombreEvento);
        vars.put("codigo_viaje", codigoViaje);
        vars.put("estado_general", estadoGeneral);
        vars.put("hotel", hotel);
        vars.put("habitacion", habitacion);
        vars.put("grupo", grupo);

        // Alias retrocompatibles
        vars.put("nombre_participante", nombres);
        vars.put("apellidos_participante", apellidos);
        vars.put("nombre_completo", escape(participante.getNombreCompleto()));
        vars.put("email_participante", escape(participante.getEmail()));
        vars.put("telefono_participante", escape(participante.getTelefono()));
        vars.put("nro_documento", escape(participante.getIdentificador()));
        vars.put("tipo_documento", escape(participante.getTipoDocumento()));
        vars.put("pais", escape(participante.getPais()));

        String urlFinal = urlActualizacion;
        if (evento != null && evento.getSlug() != null && urlActualizacion != null && !urlActualizacion.contains("?")) {
            urlFinal = urlActualizacion + "?evento=" + evento.getSlug();
        }
        vars.put("url_actualizacion", requiereViajes && urlFinal != null ? escape(urlFinal) : "");

        String fechaReg = participante.getFechaRegistro() != null
                ? participante.getFechaRegistro().format(DATE_FMT)
                : "—";
        vars.put("fecha_registro", escape(fechaReg));

        String boletoLink = "";
        if (evento != null && moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.BOLETOS)) {
            boletoLink = (urlBoleto != null && !urlBoleto.isBlank())
                    ? urlBoleto + "/" + participante.getId()
                    : "/api/v1/boletos/preview/" + participante.getId();
        }
        vars.put("enlace_boleto", escape(boletoLink));

        return vars;
    }

    private String escape(String val) {
        if (val == null) {
            return "";
        }
        return HtmlUtils.htmlEscape(val.trim());
    }

    private String reemplazarPlaceholders(String texto, Map<String, String> vars) {
        if (texto == null) {
            return "";
        }
        Matcher matcher = PLACEHOLDER_PATTERN.matcher(texto);
        StringBuilder resultado = new StringBuilder();
        while (matcher.find()) {
            String clave = matcher.group(1);
            String valor = vars.getOrDefault(clave, "");
            matcher.appendReplacement(resultado, Matcher.quoteReplacement(valor));
        }
        matcher.appendTail(resultado);
        return resultado.toString();
    }
}
