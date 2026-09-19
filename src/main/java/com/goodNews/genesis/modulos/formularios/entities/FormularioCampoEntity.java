package com.goodNews.genesis.modulos.formularios.entities;

import com.fasterxml.jackson.databind.JsonNode;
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

    // ==========================================
    // 1. IDENTIFICADOR Y CAMPOS DE BASE DE DATOS
    // ==========================================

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
    @Builder.Default
    private Boolean requerido = false;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    @Builder.Default
    private List<String> opciones = new ArrayList<>(); // Para tipos SELECT, RADIO, etc.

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
    private Boolean esEsencial = false; // true para campos que el sistema no puede borrar
}
