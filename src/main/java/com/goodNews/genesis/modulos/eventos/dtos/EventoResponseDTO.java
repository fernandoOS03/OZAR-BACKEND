package com.goodNews.genesis.modulos.eventos.dtos;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Data
public class EventoResponseDTO {

    private UUID id;
    private String nombre;
    private String descripcion;
    private String slug;
    private LocalDate fechaInicio;
    private LocalDate fechaFin;
    private boolean requierePagos;
    private boolean requiereViajes;
    private boolean requiereHoteles;
    private boolean requiereGrupos;
    private boolean requiereBoletos;
    private boolean requiereCorreos;

    @JsonProperty("requiereFotochecks")
    @JsonAlias({"requiere_fotochecks", "requiereFotocheck", "requiere_fotocheck"})
    private boolean requiereFotochecks;

    @JsonProperty("requiere_fotochecks")
    public boolean isRequiere_fotochecks() {
        return requiereFotochecks;
    }

    private String tenantId;
    
    // Virtual fields for dashboard representation (mocking some metrics for now)
    private String status;
    private Integer participantsCount;
    private String revenue;

    // Mapa de módulos habilitados con sus estados posibles
    private Map<String, List<String>> modulosHabilitados;

    /**
     * Configuración visual del formulario de registro. Solo lo visual: las
     * preguntas no van aquí, se leen de `campos_formulario`.
     * `null` cuando el evento nunca se configuró.
     */
    private JsonNode formConfig;

}
