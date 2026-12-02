package com.zendov.modulos.grupos.repositories;

import java.util.Map;
import java.util.UUID;

/**
 * Proyección de listado de grupos para evitar cargar entidades completas de participantes en memoria.
 */
public interface GrupoListadoProjection {

    UUID getId();

    String getNombre();

    String getGenero();

    Integer getEdadMinima();

    Integer getEdadMaxima();

    Integer getCapacidadMax();

    Map<String, Object> getCriteriosDinamicos();

    UUID getMaestroId();

    String getMaestroNombres();

    String getMaestroApellidos();

    Long getAlumnosActuales();
}
