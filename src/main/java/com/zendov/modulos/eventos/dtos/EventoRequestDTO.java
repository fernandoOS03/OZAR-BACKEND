package com.zendov.modulos.eventos.dtos;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import java.time.LocalDate;

@Data
public class EventoRequestDTO {

    @NotBlank(message = "El nombre del evento es obligatorio")
    private String nombre;

    @NotBlank(message = "El slug es obligatorio")
    private String slug;

    @NotNull(message = "La fecha de inicio es obligatoria")
    private LocalDate fechaInicio;

    @NotNull(message = "La fecha de fin es obligatoria")
    private LocalDate fechaFin;

    private boolean requierePagos = true;
    private boolean requiereViajes = true;
    private boolean requiereHoteles = true;
    private boolean requiereGrupos = true;
    private boolean requiereBoletos = true;
    private boolean requiereCorreos = true;

    @JsonProperty("requiereFotochecks")
    @JsonAlias({ "requiere_fotochecks", "requiereFotocheck", "requiere_fotocheck" })
    private boolean requiereFotochecks = true;

    @jakarta.validation.Valid
    private FormConfigRequestDTO configuracion;

    @jakarta.validation.Valid
    private java.util.List<com.zendov.modulos.formularios.dtos.FormularioCampoBulkItemDTO> camposIniciales;

}
