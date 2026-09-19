package com.goodNews.genesis.modulos.correos.entities;

import com.goodNews.genesis.shared.enums.TipoDisparadorEnum;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Representa la plantilla de correo configurable para un tipo de disparador
 * dentro del schema (evento) del tenant actual.
 *
 * <p>El {@code cuerpoHtml} puede contener placeholders de la forma {@code {{variable}}}
 * que son reemplazados en tiempo de ejecución por {@code PlantillaCorreoService}.</p>
 */
@Entity
@Table(name = "plantillas_correo")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlantillaCorreoEntity {

    // ==========================================
    // 1. IDENTIFICADOR Y CAMPOS DE BASE DE DATOS
    // ==========================================

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /**
     * Tipo de acción/evento que dispara el envío.
     * Restricción UNIQUE en BD: solo puede existir una plantilla por disparador por evento.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_disparador", nullable = false, unique = true, length = 50)
    private TipoDisparadorEnum tipoDisparador;

    /** Si está en false, el correo NO se envía para este disparador. */
    @Column(nullable = false)
    @Builder.Default
    private Boolean activa = true;

    /** Asunto del correo. Puede contener placeholders {{...}}. */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String asunto;

    /**
     * Cuerpo HTML del correo. Puede contener placeholders {{...}}.
     * El administrador puede usar HTML completo.
     */
    @Column(name = "cuerpo_html", nullable = false, columnDefinition = "TEXT")
    private String cuerpoHtml;

    /**
     * Si true, se agrega al cuerpo un bloque con los datos del registro
     * (nombres, documento, país, etc.) al final del correo.
     */
    @Column(name = "incluir_resumen", nullable = false)
    @Builder.Default
    private Boolean incluirResumen = false;

    /**
     * Si true, se agrega al cuerpo el bloque de {@code textoPautas}
     * (instrucciones, pautas de asistencia, etc.).
     */
    @Column(name = "incluir_pautas", nullable = false)
    @Builder.Default
    private Boolean incluirPautas = false;

    /**
     * Texto (puede ser HTML) de las pautas de asistencia.
     * Solo se usa si {@code incluirPautas} es true.
     */
    @Column(name = "texto_pautas", columnDefinition = "TEXT")
    private String textoPautas;

    /** Fecha de la última modificación de la plantilla. */
    @Column(name = "fecha_actualizacion")
    private LocalDateTime fechaActualizacion;

    // ==========================================
    // 2. CICLO DE VIDA JPA (Lifecycle Callbacks)
    // ==========================================

    @PrePersist
    @PreUpdate
    public void onUpdate() {
        this.fechaActualizacion = LocalDateTime.now();
    }
}
