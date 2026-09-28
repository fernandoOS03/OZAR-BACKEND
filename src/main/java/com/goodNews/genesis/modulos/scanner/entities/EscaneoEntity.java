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

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "participante_id", nullable = false)
    private UUID participanteId;

    @Column(name = "evento_id", nullable = false)
    private UUID eventoId;

    @Column(name = "fecha_escaneo", nullable = false)
    private LocalDateTime fechaEscaneo;

    @Column(name = "estado", nullable = false)
    @Builder.Default
    private Boolean estado = true;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "beneficio_id", nullable = false)
    private BeneficioEntity beneficio;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "staff_id")
    private StaffEntity staff;

    @PrePersist
    public void onCreate() {
        if (this.fechaEscaneo == null) {
            this.fechaEscaneo = LocalDateTime.now();
        }
    }
}