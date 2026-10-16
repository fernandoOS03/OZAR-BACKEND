package com.goodNews.genesis.modulos.hoteles.repositories;

import java.util.Map;
import java.util.UUID;

/**
 * Fila plana del listado de hoteles. La ocupación se calcula en la misma
 * consulta para evitar inicializar las colecciones de participantes.
 */
public interface HotelListadoProjection {

    UUID getHotelId();

    String getNombre();

    String getDireccion();

    UUID getHabitacionId();

    String getNumero();

    Integer getCapacidadMax();

    String getGenero();

    Integer getEdadMinima();

    Integer getEdadMaxima();

    Map<String, Object> getCriteriosDinamicos();

    Long getOcupacionActual();
}
