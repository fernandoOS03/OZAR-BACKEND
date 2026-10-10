package com.goodNews.genesis.modulos.eventos.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "event_configurations", schema = "public")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventConfiguration {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "evento_id", nullable = false, unique = true)
    private EventoEntity evento;

    @Column(name = "pagos_activo", nullable = false)
    private boolean pagosActivo;

    @Column(name = "viajes_activo", nullable = false)
    private boolean viajesActivo;

    @Column(name = "hoteles_activo", nullable = false)
    private boolean hotelesActivo;

    @Column(name = "grupos_activo", nullable = false)
    private boolean gruposActivo;

    @Column(name = "fotochecks_activo", nullable = false)
    private boolean fotochecksActivo;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @PrePersist
    public void onCreate() {
        OffsetDateTime now = OffsetDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = OffsetDateTime.now();
    }

    public boolean hasLogistica() {
        return hotelesActivo || gruposActivo || fotochecksActivo;
    }

    public static EventConfiguration fromEvento(EventoEntity evento) {
        return EventConfiguration.builder()
                .evento(evento)
                .pagosActivo(evento.isRequierePagos())
                .viajesActivo(evento.isRequiereViajes())
                .hotelesActivo(evento.isRequiereHoteles())
                .gruposActivo(evento.isRequiereGrupos())
                .fotochecksActivo(evento.isRequiereFotochecks())
                .build();
    }
}
