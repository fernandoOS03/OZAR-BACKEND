package com.goodNews.genesis.modulos.formularios.entities;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.goodNews.genesis.modulos.formularios.enums.TipoCampoEnum;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "campos_formulario")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FormularioCampoEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @NotBlank
    @Column(nullable = false, length = 50)
    private String llave;

    @NotBlank
    @Column(nullable = false, length = 150)
    private String etiqueta;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TipoCampoEnum tipo;

    @NotNull
    @Column(nullable = false)
    @Builder.Default
    private Boolean requerido = false;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private JsonNode opciones;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "reglas_validacion", columnDefinition = "jsonb")
    private JsonNode reglasValidacion;

    @NotNull
    @Column(nullable = false)
    @Builder.Default
    private Integer orden = 0;

    @NotNull
    @Column(name = "es_esencial", nullable = false)
    @Builder.Default
    private Boolean esEsencial = false;

    public void setOpciones(List<String> opcionesList) {
        if (opcionesList == null) {
            this.opciones = null;
        } else {
            ObjectMapper mapper = new ObjectMapper();
            this.opciones = mapper.valueToTree(opcionesList);
        }
    }

    public void setOpciones(JsonNode opcionesNode) {
        this.opciones = opcionesNode;
    }

    public List<String> getOpcionesComoLista() {
        if (opciones == null || !opciones.isArray()) {
            return List.of();
        }
        List<String> list = new ArrayList<>();
        for (JsonNode item : opciones) {
            if (item.isTextual()) {
                list.add(item.asText());
            }
        }
        return list;
    }
}