package com.goodNews.genesis.modulos.participantes.dtos;

import java.time.LocalDateTime;

import com.goodNews.genesis.modulos.viajes.dtos.ViajeData;
import com.goodNews.genesis.shared.enums.MedTransporteEnum;

import jakarta.validation.constraints.NotNull;

public record ParticipanteRegistroDTO(

        @NotNull(message = "Las respuestas dinámicas no pueden ser nulas")
        java.util.Map<String, Object> respuestasDinamicas,

        ViajeRegistroDTO viaje
) {
}
