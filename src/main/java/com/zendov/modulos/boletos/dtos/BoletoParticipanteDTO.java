package com.zendov.modulos.boletos.dtos;

import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;

public record BoletoParticipanteDTO(

        UUID id,

        // Datos personales
        String nombres,
        String apellidos,
        String tipoDocumento,
        String nroDocumento,
        String sede,
        String pais,
        String rol,
        String nroBus,
        String hotel,
        String nroHabitacion,
        String maestro,
        String grupo,

        String nombreEvento,
        String fechasEvento,
        String lugarEvento,

        // Recursos dinámicos (Cloudflare R2 / config de evento)
        String logoUrl,
        String fondoUrl

) {

    /**
     * Constructor retrocompatible de 16 parámetros sin recursos dinámicos.
     */
    public BoletoParticipanteDTO(
            UUID id,
            String nombres,
            String apellidos,
            String tipoDocumento,
            String nroDocumento,
            String sede,
            String pais,
            String rol,
            String nroBus,
            String hotel,
            String nroHabitacion,
            String maestro,
            String grupo,
            String nombreEvento,
            String fechasEvento,
            String lugarEvento) {
        this(
                id,
                nombres,
                apellidos,
                tipoDocumento,
                nroDocumento,
                sede,
                pais,
                rol,
                nroBus,
                hotel,
                nroHabitacion,
                maestro,
                grupo,
                nombreEvento,
                fechasEvento,
                lugarEvento,
                null,
                null);
    }

    /**
     * Constructor de mapeo directo desde la entidad de participantes.
     * Los datos logísticos se inicializan con valores por defecto.
     * Los datos del evento y recursos gráficos se obtienen de {@link EventoEntity}
     * si está disponible.
     */
    public BoletoParticipanteDTO(ParticipantsEntity entity,
            String nroBus, String hotel, String nroHabitacion,
            String maestro, String grupo,
            EventoEntity evento) {
        this(
                entity != null ? entity.getId() : null,
                entity != null ? entity.getNombres() : null,
                entity != null ? entity.getApellidos() : null,
                entity != null && entity.getRespuestasDinamicas() != null
                        && entity.getRespuestasDinamicas().containsKey("tipoDocumento")
                                ? String.valueOf(entity.getRespuestasDinamicas().get("tipoDocumento"))
                                : "DNI",
                entity != null && entity.getIdentificador() != null ? entity.getIdentificador() : "N/A",
                entity != null && entity.getRespuestasDinamicas() != null
                        && entity.getRespuestasDinamicas().containsKey("sede")
                                ? String.valueOf(entity.getRespuestasDinamicas().get("sede")).replace("_", " ")
                                : "N/A",
                entity != null && entity.getPais() != null ? entity.getPais() : "",
                entity != null && entity.getRespuestasDinamicas() != null
                        && entity.getRespuestasDinamicas().containsKey("rol")
                                ? String.valueOf(entity.getRespuestasDinamicas().get("rol"))
                                : "PARTICIPANTE",
                nroBus != null ? nroBus : "Por confirmar",
                hotel != null ? hotel : "Por confirmar",
                nroHabitacion != null ? nroHabitacion : "Por confirmar",
                maestro != null ? maestro : "Por confirmar",
                grupo != null ? grupo : "Por confirmar",
                // Datos del evento dinámicos
                evento != null && evento.getNombre() != null && !evento.getNombre().isBlank() ? evento.getNombre()
                        : "Evento",
                evento != null && evento.getFechaInicio() != null && evento.getFechaFin() != null
                        ? evento.getFechaInicio() + " - " + evento.getFechaFin()
                        : (evento != null && evento.getFechaInicio() != null ? evento.getFechaInicio().toString()
                                : "Por confirmar"),
                "Por confirmar",
                extraerLogoUrl(evento),
                extraerFondoUrl(evento));
    }

    private static String extraerLogoUrl(EventoEntity evento) {
        if (evento == null || evento.getFormConfig() == null) {
            return null;
        }
        JsonNode fc = evento.getFormConfig();
        if (fc.hasNonNull("logoUrl"))
            return fc.get("logoUrl").asText();
        if (fc.hasNonNull("logo_url"))
            return fc.get("logo_url").asText();
        if (fc.hasNonNull("logo"))
            return fc.get("logo").asText();
        return null;
    }

    private static String extraerFondoUrl(EventoEntity evento) {
        if (evento == null || evento.getFormConfig() == null) {
            return null;
        }
        JsonNode fc = evento.getFormConfig();
        if (fc.hasNonNull("fondoUrl"))
            return fc.get("fondoUrl").asText();
        if (fc.hasNonNull("fondo_url"))
            return fc.get("fondo_url").asText();
        if (fc.hasNonNull("bannerUrl"))
            return fc.get("bannerUrl").asText();
        if (fc.hasNonNull("banner_url"))
            return fc.get("banner_url").asText();
        if (fc.hasNonNull("backgroundImage"))
            return fc.get("backgroundImage").asText();
        return null;
    }

    /**
     * Nombre completo para mostrar en el boleto: "APELLIDOS, Nombres".
     * Si apellidos o nombres es null o vacío, devuelve el disponible sin lanzar
     * NPE.
     */
    public String nombreCompleto() {
        boolean hasApellidos = apellidos != null && !apellidos.isBlank();
        boolean hasNombres = nombres != null && !nombres.isBlank();

        if (hasApellidos && hasNombres) {
            return apellidos.trim().toUpperCase() + ", " + nombres.trim();
        } else if (hasApellidos) {
            return apellidos.trim().toUpperCase();
        } else if (hasNombres) {
            return nombres.trim();
        }
        return "PARTICIPANTE";
    }

    /**
     * Nombre sugerido para el archivo PDF adjunto.
     * Si apellidos o nombreEvento son null o vacíos, genera un nombre por defecto
     * seguro (ej. boleto-evento-${id}.pdf).
     */
    public String nombreArchivoPdf() {
        String idStr = (id != null) ? id.toString() : "ticket";

        String eventoSlug = (nombreEvento != null)
                ? nombreEvento.toLowerCase().trim()
                        .replace(" ", "-")
                        .replaceAll("[^a-z0-9\\-]", "")
                        .replaceAll("-+", "-")
                        .replaceAll("^-|-$", "")
                : "";
        if (eventoSlug.isBlank()) {
            eventoSlug = "evento";
        }

        String apellidoSlug = (apellidos != null)
                ? apellidos.toLowerCase().trim()
                        .replace(" ", "-")
                        .replaceAll("[^a-z0-9\\-]", "")
                        .replaceAll("-+", "-")
                        .replaceAll("^-|-$", "")
                : "";

        if (apellidoSlug.isBlank()) {
            return "boleto-" + eventoSlug + "-" + idStr + ".pdf";
        }

        return "boleto-" + eventoSlug + "-" + apellidoSlug + ".pdf";
    }
}
