package com.goodNews.genesis.modulos.scanner.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Registro de un escaneo QR de un beneficio por un participante.
 *
 * NOTA ARQUITECTÓNICA: participanteId es un UUID simple — NO tiene @ManyToOne
 * porque referencia a {tenant_schema}.participantes y PostgreSQL no permite
 * FK cross-schema. La integridad referencial se garantiza en la capa de servicio.
 *
 * El constraint UNIQUE (participante_id, beneficio_id) en BD (migración V18)
 * previene la redención duplicada incluso bajo alta concurrencia.
 */
@Data
@Builder
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(
    name = "escaneos",
    schema = "public",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uq_escaneo_participante_beneficio",
            columnNames = {"participante_id", "beneficio_id"}
        )
    }
)
public class EscaneoEntity {

    // ==========================================
    // 1. IDENTIFICADOR Y CAMPOS DE BASE DE DATOS
    // ==========================================

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /**
     * ID del participante en el schema del tenant.
     * No tiene @ManyToOne: FK cross-schema no existe en PostgreSQL.
     */
    @Column(name = "participante_id", nullable = false)
    private UUID participanteId;

    /**
     * evento_id: scope directo para auditoría global sin cross-schema JOIN.
     */
    @Column(name = "evento_id", nullable = false)
    private UUID eventoId;

    @Column(name = "fecha_escaneo", nullable = false)
    private LocalDateTime fechaEscaneo;

    @Column(name = "estado", nullable = false)
    @Builder.Default
    private Boolean estado = true;

    // ==========================================
    // 2. RELACIONES JPA
    // ==========================================

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "beneficio_id", nullable = false)
    private BeneficioEntity beneficio;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "staff_id")
    private StaffEntity staff;

    // ==========================================
    // 3. CICLO DE VIDA JPA (Lifecycle Callbacks)
    // ==========================================

    @PrePersist
    public void onCreate() {
        if (this.fechaEscaneo == null) {
            this.fechaEscaneo = LocalDateTime.now();
        }
    }
}
