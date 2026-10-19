package com.zendov.eventos.modulos.participantes.dtos;

import java.util.Map;

import com.zendov.eventos.modulos.viajes.dtos.ViajeRegistroDTO;
import jakarta.validation.constraints.NotNull;

public record ParticipanteRegistroDTO(

                @NotNull(message = "Las respuestas dinámicas no pueden ser nulas") Map<String, Object> respuestasDinamicas,
                ViajeRegistroDTO viaje,
                Boolean origenAdmin) {
}
