package com.goodNews.genesis.modulos.formularios.entities;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.goodNews.genesis.modulos.formularios.enums.TipoCampoEnum;

import lombok.Data;
import jakarta.persistence.Id;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "campos_formulario")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class FormularioCampoEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @NotBlank
    @Column(nullable = false, length = 50)
    private String llave; // Ej: nombres, tallaPolo, alergias

    @NotBlank
    @Column(nullable = false, length = 150)
    private String etiqueta; // Ej: Nombres Completos, ¿Qué talla de polo eres?

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TipoCampoEnum tipo; // TEXT, NUMBER, SELECT, etc.

    @NotNull
    @Column(nullable = false)
    private Boolean requerido = false;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private List<String> opciones = new ArrayList<>(); // Para tipos SELECT, RADIO, etc.

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "reglas_validacion", columnDefinition = "jsonb")
    private com.fasterxml.jackson.databind.JsonNode reglasValidacion;

    @NotNull
    @Column(nullable = false)
    private Integer orden = 0;

    @NotNull
    @Column(name = "es_esencial", nullable = false)
    private Boolean esEsencial = false; // true para campos que el sistema no puede borrar

}
