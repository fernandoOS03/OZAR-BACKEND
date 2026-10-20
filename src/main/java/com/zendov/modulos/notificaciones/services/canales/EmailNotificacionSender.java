package com.zendov.modulos.notificaciones.services.canales;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.zendov.modulos.boletos.services.BoletoService;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.notificaciones.entities.PlantillaNotificacionEntity;
import com.zendov.modulos.notificaciones.model.NotificacionContexto;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.shared.enums.CanalNotificacionEnum;
import com.zendov.shared.utils.LogMasker;
import com.zendov.modulos.notificaciones.services.EmailService;
import com.zendov.modulos.notificaciones.services.EmailWithAttachmentService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
public class EmailNotificacionSender implements NotificacionCanalSender {

    private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile("\\{\\{(\\w+)\\}\\}");

    private final EmailService emailService;
    private final EmailWithAttachmentService emailWithAttachmentService;
    private final BoletoService boletoService;

    public EmailNotificacionSender(EmailService emailService,
            EmailWithAttachmentService emailWithAttachmentService,
            BoletoService boletoService) {
        this.emailService = emailService;
        this.emailWithAttachmentService = emailWithAttachmentService;
        this.boletoService = boletoService;
    }

    @Override
    public CanalNotificacionEnum getCanal() {
        return CanalNotificacionEnum.EMAIL;
    }

    @Override
    public void enviar(NotificacionContexto contexto) {
        ParticipantsEntity participante = contexto.getParticipante();
        if (participante == null) {
            log.warn("[Email] Participante no provisto. Notificación '{}' cancelada.", contexto.getTipoDisparador());
            return;
        }

        String email = participante.getEmail();
        if (email == null || email.isBlank()) {
            log.warn("[Email] Participante {} no tiene email registrado. Notificación '{}' no enviada.",
                    participante.getId(), contexto.getTipoDisparador());
            return;
        }

        PlantillaNotificacionEntity plantilla = contexto.getPlantilla();
        EventoEntity evento = contexto.getEvento();
        Map<String, String> vars = contexto.getVariables() != null ? contexto.getVariables() : Map.of();

        String cuerpoEnsamblado = ensamblarCuerpoHtml(plantilla, vars, evento);
        String cuerpoFinal = reemplazarPlaceholders(cuerpoEnsamblado, vars);
        String asuntoFinal = reemplazarPlaceholders(plantilla.getAsunto() != null ? plantilla.getAsunto() : "", vars);

        boolean adjuntarBoleto = Boolean.TRUE.equals(plantilla.getAdjuntarBoleto())
                && evento != null
                && evento.isRequiereBoletos();

        if (adjuntarBoleto) {
            try {
                byte[] pdfBytes = boletoService.generarPdfParticipante(participante.getId());
                String doc = participante.getIdentificador() != null && !participante.getIdentificador().isBlank()
                        ? participante.getIdentificador()
                        : participante.getId().toString();
                String nombreArchivo = "boleto-" + doc + ".pdf";

                emailWithAttachmentService.sendEmailWithPdf(email, asuntoFinal, cuerpoFinal, pdfBytes, nombreArchivo);
                log.info("[Email] Notificación '{}' con boleto adjunto enviada a {} (participante {})",
                        contexto.getTipoDisparador(), LogMasker.maskEmail(email), participante.getId());
                return;
            } catch (Exception ex) {
                log.error(
                        "[Email] Falló la generación o envío de boleto PDF adjunto para participante {}: {}. Procediendo con email estándar.",
                        participante.getId(), ex.getMessage(), ex);
            }
        }

        emailService.sendEmail(email, asuntoFinal, cuerpoFinal);
        log.info("[Email] Notificación '{}' enviada a {} (participante {})",
                contexto.getTipoDisparador(), LogMasker.maskEmail(email), participante.getId());
    }

    public String ensamblarCuerpoHtml(PlantillaNotificacionEntity plantilla, Map<String, String> vars,
            EventoEntity evento) {
        String base = plantilla.getCuerpo() != null ? plantilla.getCuerpo() : "";
        StringBuilder sb = new StringBuilder(base);

        if (Boolean.TRUE.equals(plantilla.getIncluirResumen())) {
            sb.append(construirBloqueResumen(vars, evento));
        }

        if (Boolean.TRUE.equals(plantilla.getIncluirPautas())
                && plantilla.getTextoPautas() != null
                && !plantilla.getTextoPautas().isBlank()) {
            sb.append("<hr style='margin:24px 0;border:none;border-top:1px solid #ddd;'/>");
            sb.append("<h3 style='color:#1a1a2e;'>Pautas de asistencia</h3>");
            sb.append(plantilla.getTextoPautas());
        }

        if (Boolean.TRUE.equals(plantilla.getIncluirEnlaceBoleto())
                && evento != null
                && evento.isRequiereBoletos()
                && vars.containsKey("enlace_boleto")
                && !vars.get("enlace_boleto").isBlank()
                && !base.contains("{{enlace_boleto}}")) {
            sb.append("<div style='margin-top:24px;text-align:center;'>")
                    .append("<a href='").append(vars.get("enlace_boleto"))
                    .append("' style='display:inline-block;padding:12px 24px;background-color:#1a1a2e;color:#ffffff;text-decoration:none;border-radius:6px;font-weight:bold;'>")
                    .append("Ver y Descargar Boleto</a></div>");
        }

        return sb.toString();
    }

    private String construirBloqueResumen(Map<String, String> vars, EventoEntity evento) {
        boolean requiereViajes = evento == null || evento.isRequiereViajes();

        StringBuilder sb = new StringBuilder();
        sb.append("<hr style='margin:24px 0;border:none;border-top:1px solid #ddd;'/>");
        sb.append("<h3 style='color:#1a1a2e;'>Resumen de tu registro</h3>");
        sb.append("<table style='width:100%;font-family:Arial,sans-serif;font-size:0.9em;'>");
        sb.append("<tr><td><b>Nombre:</b></td><td>").append(vars.getOrDefault("nombre_participante", "")).append(" ")
                .append(vars.getOrDefault("apellidos_participante", "")).append("</td></tr>");
        sb.append("<tr><td><b>Documento:</b></td><td>").append(vars.getOrDefault("nro_documento", ""))
                .append("</td></tr>");
        sb.append("<tr><td><b>País:</b></td><td>").append(vars.getOrDefault("pais", "")).append("</td></tr>");
        if (requiereViajes && vars.containsKey("codigo_viaje") && !vars.get("codigo_viaje").isBlank()) {
            sb.append("<tr><td><b>Código de viaje:</b></td><td>").append(vars.get("codigo_viaje")).append("</td></tr>");
        }
        sb.append("<tr><td><b>Fecha de registro:</b></td><td>").append(vars.getOrDefault("fecha_registro", ""))
                .append("</td></tr>");
        sb.append("</table>");
        return sb.toString();
    }

    public String reemplazarPlaceholders(String texto, Map<String, String> vars) {
        if (texto == null)
            return "";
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
