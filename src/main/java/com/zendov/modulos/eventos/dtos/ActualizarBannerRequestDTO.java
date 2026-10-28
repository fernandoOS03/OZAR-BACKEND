package com.zendov.modulos.eventos.dtos;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ActualizarBannerRequestDTO {

    @Size(max = 1000, message = "La URL del banner no puede exceder los 1000 caracteres")
    private String bannerUrl;
}
