package com.goodNews.genesis.modulos.scanner.entities;

import java.time.LocalDateTime;
import java.util.UUID;

import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;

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
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "escaneos", schema = "public")
public class EscaneoEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "participante_id", nullable = false)
    private ParticipantsEntity participante;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "beneficio_id", nullable = false)
    private BeneficioEntity beneficio;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "staff_id")
    private StaffEntity staff;

    @Column(name = "fecha_escaneo", nullable = false)
    private LocalDateTime fechaEscaneo;

    @Column(name = "estado", nullable = false)
    private Boolean estado = true;

    @PrePersist
    public void onCreate() {
        if (this.fechaEscaneo == null) {
            this.fechaEscaneo = LocalDateTime.now();
        }
        if (this.estado == null) {
            this.estado = true;
        }
    }
}
