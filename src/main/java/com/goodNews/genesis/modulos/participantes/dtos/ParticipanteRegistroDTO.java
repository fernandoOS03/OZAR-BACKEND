package com.goodNews.genesis.modulos.participantes.dtos;

import java.util.Map;

import jakarta.validation.constraints.NotNull;

public record ParticipanteRegistroDTO(

                @NotNull(message = "Las respuestas dinámicas no pueden ser nulas") Map<String, Object> respuestasDinamicas,
                ViajeRegistroDTO viaje,
                Boolean origenAdmin) {
}
