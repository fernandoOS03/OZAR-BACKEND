package com.zendov.modulos.eventos.dtos;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class EventoRequestDTO {

    @NotBlank(message = "El nombre del evento es obligatorio")
    @Size(max = 100, message = "El nombre no puede superar 100 caracteres")
    private String nombre;

    @NotBlank(message = "El slug es obligatorio")
    @Size(min = 3, max = 50, message = "El slug debe tener entre 3 y 50 caracteres")
    @Pattern(regexp = "^[a-z0-9]+(?:-[a-z0-9]+)*$", message = "El slug solo puede contener letras minúsculas, números y guiones simples")
    private String slug;

    @Size(max = 1000, message = "La URL del banner no puede superar 1000 caracteres")
    private String bannerUrl;

    private boolean requierePagos = false;
    private boolean requiereViajes = false;
    private boolean requiereHoteles = false;
    private boolean requiereGrupos = false;
    private boolean requiereBoletos = false;

    @JsonProperty("requiereCorreos")
    @JsonAlias({ "requiereNotificaciones", "requiere_notificaciones" })
    private boolean requiereCorreos = false;

    @JsonProperty("requiereFotochecks")
    @JsonAlias({ "requiere_fotochecks", "requiereFotocheck", "requiere_fotocheck" })
    private boolean requiereFotochecks = false;

    @JsonProperty("requiereCheckin")
    @JsonAlias({ "requiere_checkin" })
    private boolean requiereCheckin = false;

    @jakarta.validation.Valid
    private FormConfigRequestDTO configuracion;

    @jakarta.validation.Valid
    private java.util.List<com.zendov.modulos.formularios.dtos.FormularioCampoBulkItemDTO> camposIniciales;

}
