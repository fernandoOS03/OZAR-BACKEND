package com.zendov.modulos.grupos.dtos;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.zendov.modulos.grupos.entities.GrupoEntity;
import com.zendov.modulos.grupos.repositories.GrupoListadoProjection;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;

/**
 * DTO de respuesta de un grupo.
 * Usado tanto para lista (sin {@code miembros}) como para detalle (con
 * {@code miembros}).
 */
public record GrupoResponseDTO(
        UUID id,
        String nombre,
        String genero,
        Integer edadMinima,
        Integer edadMaxima,
        Integer capacidadMax,
        Map<String, Object> criteriosDinamicos,
        Integer alumnosActuales,
        UUID maestroId,
        String maestroNombre,
        List<MiembroDTO> miembros) {

    // DTO interno para cada alumno del grupo.
    // Incluye pais, genero y fechaNacimiento para mostrar el mismo
    // bloque de información de participante en todos los módulos.
    public record MiembroDTO(
            UUID id,
            String nombres,
            String apellidos,
            String nroDocumento,
            String pais,
            String genero,
            LocalDate fechaNacimiento) {
        public MiembroDTO(ParticipantsEntity p) {
            this(
                    p.getId(),
                    p.getNombres(),
                    p.getApellidos(),
                    p.getIdentificador(),
                    p.getPais(),
                    p.getGenero(),
                    p.getFechaNacimiento());
        }
    }

    // Constructor a partir de proyección optimizada — para el listado sin hidratar entidades completas
    public GrupoResponseDTO(GrupoListadoProjection projection) {
        this(
                projection.getId(),
                projection.getNombre(),
                projection.getGenero(),
                projection.getEdadMinima(),
                projection.getEdadMaxima(),
                projection.getCapacidadMax(),
                projection.getCriteriosDinamicos(),
                projection.getAlumnosActuales() != null ? projection.getAlumnosActuales().intValue() : 0,
                projection.getMaestroId(),
                formatearNombreMaestro(projection.getMaestroNombres(), projection.getMaestroApellidos()),
                null);
    }

    // Constructor de resumen — para el listado (sin lista de miembros)
    public GrupoResponseDTO(GrupoEntity grupo) {
        this(
                grupo.getId(),
                grupo.getNombre(),
                generoName(grupo),
                grupo.getEdadMinima(),
                grupo.getEdadMaxima(),
                grupo.getCapacidadMax(),
                grupo.getCriteriosDinamicos(),
                calcularAlumnos(grupo),
                maestroId(grupo),
                maestroNombre(grupo),
                null);
    }

    // Constructor de detalle — con lista completa de alumnos
    public GrupoResponseDTO(GrupoEntity grupo, List<ParticipantsEntity> alumnos) {
        this(
                grupo.getId(),
                grupo.getNombre(),
                generoName(grupo),
                grupo.getEdadMinima(),
                grupo.getEdadMaxima(),
                grupo.getCapacidadMax(),
                grupo.getCriteriosDinamicos(),
                alumnos.size(),
                maestroId(grupo),
                maestroNombre(grupo),
                alumnos.stream().map(MiembroDTO::new).toList());
    }

    // =========================================================
    // Helpers estáticos — centralizan la lógica null-safe
    // En Java no existe el operador ?. de Kotlin, así que lo
    // encapsulamos en métodos para no repetir el ternario en
    // cada constructor.
    // =========================================================

    private static String formatearNombreMaestro(String nombres, String apellidos) {
        if (nombres == null && apellidos == null) {
            return null;
        }
        String n = nombres != null ? nombres.trim() : "";
        String a = apellidos != null ? apellidos.trim() : "";
        String completo = (n + " " + a).trim();
        return completo.isEmpty() ? null : completo;
    }

    private static String generoName(GrupoEntity g) {
        return g.getGenero();
    }

    private static UUID maestroId(GrupoEntity g) {
        return g.getMaestro() != null ? g.getMaestro().getId() : null;
    }

    private static String maestroNombre(GrupoEntity g) {
        if (g.getMaestro() == null)
            return null;
        return g.getMaestro().getNombres() + " " + g.getMaestro().getApellidos();
    }

    private static int calcularAlumnos(GrupoEntity g) {
        if (g.getParticipantes() == null)
            return 0;
        UUID mid = maestroId(g);
        return (int) g.getParticipantes().stream()
                .filter(p -> mid == null || !p.getId().equals(mid))
                .count();
    }
}
