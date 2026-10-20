package com.zendov.modulos.notificaciones.services.canales;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.zendov.modulos.notificaciones.entities.PlantillaNotificacionEntity;
import com.zendov.modulos.notificaciones.model.NotificacionContexto;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.shared.enums.CanalNotificacionEnum;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
public class WhatsAppNotificacionSender implements NotificacionCanalSender {

    private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile("\\{\\{(\\w+)\\}\\}");

    @Override
    public CanalNotificacionEnum getCanal() {
        return CanalNotificacionEnum.WHATSAPP;
    }

    @Override
    public void enviar(NotificacionContexto contexto) {
        ParticipantsEntity participante = contexto.getParticipante();
        if (participante == null) {
            log.warn("[WhatsApp] Participante no provisto. Notificación '{}' cancelada.", contexto.getTipoDisparador());
            return;
        }

        String telefono = participante.getTelefono();
        if (telefono == null || telefono.trim().isBlank()) {
            log.warn("[WhatsApp] Participante {} no tiene teléfono registrado. Notificación '{}' omitida.",
                    participante.getId(), contexto.getTipoDisparador());
            return;
        }

        PlantillaNotificacionEntity plantilla = contexto.getPlantilla();
        Map<String, String> vars = contexto.getVariables() != null ? contexto.getVariables() : Map.of();

        String textoEnsamblado = ensamblarTextoWhatsApp(plantilla, vars);
        String textoFormateado = reemplazarPlaceholders(textoEnsamblado, vars);

        // Log de auditoría y despacho estructurado según directiva de arquitectura
        log.info("[WhatsApp] Despachando notificación a {} para participante {}: {}",
                telefono.trim(), participante.getId(), textoFormateado);

        // Preparado para la integración con Meta WhatsApp Business Cloud API / HTTP
        // Gateway:
        // Por ejemplo:
        // metaWhatsAppApiClient.sendTextMessage(telefono.trim(), textoFormateado);
    }

    public String ensamblarTextoWhatsApp(PlantillaNotificacionEntity plantilla, Map<String, String> vars) {
        String base = plantilla.getCuerpo() != null ? plantilla.getCuerpo() : "";
        String textoPlano = convertirHtmlAWhatsAppMarkdown(base);
        StringBuilder sb = new StringBuilder(textoPlano);

        if (Boolean.TRUE.equals(plantilla.getIncluirResumen())) {
            sb.append("\n\n📋 *Resumen de registro:*")
                    .append("\n• Nombre: ").append(vars.getOrDefault("nombre_participante", "")).append(" ")
                    .append(vars.getOrDefault("apellidos_participante", ""))
                    .append("\n• Documento: ").append(vars.getOrDefault("nro_documento", ""))
                    .append("\n• País: ").append(vars.getOrDefault("pais", ""));
            if (vars.containsKey("codigo_viaje") && !vars.get("codigo_viaje").isBlank()) {
                sb.append("\n• Código de Viaje: ").append(vars.get("codigo_viaje"));
            }
            if (vars.containsKey("fecha_registro") && !vars.get("fecha_registro").isBlank()) {
                sb.append("\n• Fecha: ").append(vars.get("fecha_registro"));
            }
        }

        if (Boolean.TRUE.equals(plantilla.getIncluirPautas())
                && plantilla.getTextoPautas() != null
                && !plantilla.getTextoPautas().isBlank()) {
            sb.append("\n\n📌 *Pautas de asistencia:*\n")
                    .append(convertirHtmlAWhatsAppMarkdown(plantilla.getTextoPautas()));
        }

        if (Boolean.TRUE.equals(plantilla.getIncluirEnlaceBoleto())
                && vars.containsKey("enlace_boleto")
                && !vars.get("enlace_boleto").isBlank()
                && !base.contains("{{enlace_boleto}}")) {
            sb.append("\n\n🎟️ *Tu Boleto Digital:* ").append(vars.get("enlace_boleto"));
        }

        return sb.toString();
    }

    private String convertirHtmlAWhatsAppMarkdown(String html) {
        if (html == null)
            return "";
        return html
                .replaceAll("(?i)<br\\s*/?>", "\n")
                .replaceAll("(?i)</p>", "\n\n")
                .replaceAll("(?i)<strong>(.*?)</strong>", "*$1*")
                .replaceAll("(?i)<b>(.*?)</b>", "*$1*")
                .replaceAll("(?i)<em>(.*?)</em>", "_$1_")
                .replaceAll("(?i)<i>(.*?)</i>", "_$1_")
                .replaceAll("<[^>]+>", "")
                .trim();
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
