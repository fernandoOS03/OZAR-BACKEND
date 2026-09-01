package com.goodNews.genesis.modulos.boletos.dtos;

import java.util.UUID;

import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;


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
        String lugarEvento

) {

    /**
     * Constructor de mapeo directo desde la entidad de participantes.
     * Los datos logísticos se inicializan con valores por defecto.
     * Los datos del evento se obtienen de {@link EventoEntity} si está disponible.
     */
    public BoletoParticipanteDTO(ParticipantsEntity entity,
            String nroBus, String hotel, String nroHabitacion,
            String maestro, String grupo,
            EventoEntity evento) {
        this(
                entity.getId(),
                entity.getNombres(),
                entity.getApellidos(),
                entity.getRespuestasDinamicas() != null && entity.getRespuestasDinamicas().containsKey("tipoDocumento")
                    ? String.valueOf(entity.getRespuestasDinamicas().get("tipoDocumento"))
                    : "DNI",
                entity.getIdentificador(),
                entity.getRespuestasDinamicas() != null && entity.getRespuestasDinamicas().containsKey("sede")
                    ? String.valueOf(entity.getRespuestasDinamicas().get("sede")).replace("_", " ")
                    : "N/A",
                entity.getPais(),
                entity.getRespuestasDinamicas() != null && entity.getRespuestasDinamicas().containsKey("rol")
                    ? String.valueOf(entity.getRespuestasDinamicas().get("rol"))
                    : "PARTICIPANTE",
                nroBus,
                hotel,
                nroHabitacion,
                maestro,
                grupo,
                // Datos del evento dinámicos
                evento != null ? evento.getNombre() : "Evento",
                evento != null
                    ? evento.getFechaInicio() + " - " + evento.getFechaFin()
                    : "Por confirmar",
                evento != null && evento.getDescripcion() != null
                    ? evento.getDescripcion()
                    : "Por confirmar"
        );
    }

    /**
     * Nombre completo para mostrar en el boleto: "APELLIDOS, Nombres"
     */
    public String nombreCompleto() {
        return apellidos().toUpperCase() + ", " + nombres();
    }

    /**
     * Nombre sugerido para el archivo PDF adjunto.
     * Usa el nombre del evento en el nombre del archivo en lugar de un hardcoded "worldcamp2027".
     */
    public String nombreArchivoPdf() {
        String apellidoSlug = apellidos().toUpperCase()
                .replace(" ", "-")
                .replaceAll("[^A-Z0-9\\-]", "");
        String eventoSlug = nombreEvento()
                .toLowerCase()
                .replace(" ", "-")
                .replaceAll("[^a-z0-9\\-]", "");
        return "boleto-" + eventoSlug + "-" + apellidoSlug + ".pdf";
    }
}
