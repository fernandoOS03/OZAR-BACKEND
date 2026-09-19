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
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.UUID;

@Entity
@Table(name = "plantillas_campo", schema = "public")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlantillaCampoEntity {

    // ==========================================
    // 1. IDENTIFICADOR Y CAMPOS DE BASE DE DATOS
    // ==========================================

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 50, unique = true)
    private String llave;

    @Column(nullable = false, length = 150)
    private String etiqueta;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TipoCampoEnum tipo;

    @Column(nullable = false, length = 50)
    private String icono;

    @Column(nullable = false)
    @Builder.Default
    private Boolean requerido = true;

    @Column(nullable = false)
    @Builder.Default
    private Integer orden = 0;

    @Column(length = 20)
    private String modulo;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private JsonNode opciones;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "reglas_validacion", columnDefinition = "jsonb")
    private JsonNode reglasValidacion;
}