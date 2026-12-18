package com.zendov.modulos.participantes.dtos;

import java.util.Map;

import com.zendov.modulos.viajes.dtos.ViajeRegistroDTO;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ParticipanteRegistroDTO(

        @NotNull(message = "Las respuestas dinámicas no pueden ser nulas")
        @Size(max = 100, message = "El formulario no puede exceder 100 campos")
        Map<String, Object> respuestasDinamicas,
        ViajeRegistroDTO viaje,
        Boolean origenAdmin) {
}
