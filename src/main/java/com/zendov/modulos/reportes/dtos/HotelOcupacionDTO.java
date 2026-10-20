package com.zendov.modulos.reportes.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;

public record HotelOcupacionDTO(
        @JsonProperty("hotelId") String hotelId,
        @JsonProperty("hotelNombre") String hotelNombre,
        @JsonProperty("totalHabitaciones") int totalHabitaciones,
        @JsonProperty("capacidadTotal") int capacidadTotal,
        @JsonProperty("ocupacionActual") int ocupacionActual,
        @JsonProperty("porcentajeOcupacion") double porcentajeOcupacion) {
}
