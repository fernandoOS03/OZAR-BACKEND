package com.goodNews.genesis.modulos.eventos.entities;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.util.UUID;

@Data
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "eventos", schema = "public")
public class EventoEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 100)
    private String slug;

    @Column(nullable = false, length = 100)
    private String nombre;

    @Column(name = "fecha_inicio", nullable = false)
    private LocalDate fechaInicio;

    @Column(name = "fecha_fin", nullable = false)
    private LocalDate fechaFin;

    @Column(name = "requiere_pagos", nullable = false)
    private boolean requierePagos = true;

    @Column(name = "requiere_viajes", nullable = false)
    private boolean requiereViajes = true;

    @Column(name = "requiere_hoteles", nullable = false)
    private boolean requiereHoteles = true;

    @Column(name = "requiere_grupos", nullable = false)
    private boolean requiereGrupos = true;

    @Column(name = "requiere_boletos", nullable = false)
    private boolean requiereBoletos = true;

    @Column(name = "requiere_notificaciones", nullable = false)
    private boolean requiereNotificaciones = true;

    @Column(name = "requiere_fotochecks", nullable = false)
    private boolean requiereFotochecks = true;

    @Column(name = "tenant_id", nullable = false, unique = true, length = 100)
    private String tenantId;

    @Column(name = "activo", nullable = false)
    private boolean activo = true;

    @Column(name = "organizador_id")
    private UUID organizadorId;

    /**
     * Configuración visual del formulario: `settings` (navigationMode, theme,
     * behavior) y las etapas `welcome_*` / `success_*` del storyboard.
     *
     * <p>NO contiene preguntas. Esas viven en `campos_formulario`, dentro del
     * schema del tenant, y son la fuente de verdad. Aquí solo se guarda lo que no
     * tiene tabla propia.
     *
     * <p>{@code null} significa que el evento nunca se configuró.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "form_config", columnDefinition = "jsonb")
    private JsonNode formConfig;

    public boolean isRequiereCorreos() {
        return this.requiereNotificaciones;
    }

    public void setRequiereCorreos(boolean requiereCorreos) {
        this.requiereNotificaciones = requiereCorreos;
    }

}