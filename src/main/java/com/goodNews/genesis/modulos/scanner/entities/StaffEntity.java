package com.goodNews.genesis.modulos.scanner.entities;

import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

@Data
@Builder
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "staff", schema = "public")
public class StaffEntity {

    // ==========================================
    // 1. IDENTIFICADOR Y CAMPOS DE BASE DE DATOS
    // ==========================================

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "documento_identidad", nullable = false, length = 50)
    private String documentoIdentidad;

    /**
     * Hash BCrypt del PIN de acceso del staff.
     */
    @Column(name = "pin_acceso", nullable = false)
    private String pinAcceso;

    @Column(name = "nombre_completo", nullable = false, length = 150)
    private String nombreCompleto;

    @Column(name = "estado_activo", nullable = false)
    @Builder.Default
    private Boolean estadoActivo = true;

    // AUDITORÍA Y FECHAS
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    // ==========================================
    // 2. RELACIONES JPA
    // ==========================================

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "evento_id", nullable = false)
    private EventoEntity evento;

    // ==========================================
    // 3. CICLO DE VIDA JPA (Lifecycle Callbacks)
    // ==========================================

    @PrePersist
    public void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
