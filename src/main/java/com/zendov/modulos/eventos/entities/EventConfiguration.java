package com.zendov.modulos.eventos.entities;

import com.fasterxml.jackson.databind.JsonNode;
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
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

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

    @ToString.Exclude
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

    @Column(name = "boletos_activo", nullable = false)
    private boolean boletosActivo;

    @Column(name = "notificaciones_activo", nullable = false)
    private boolean notificacionesActivo;

    @Column(name = "checkin_activo", nullable = false)
    private boolean checkinActivo;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "fotocheck_config", columnDefinition = "jsonb")
    private JsonNode fotocheckConfig;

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

    public static EventConfiguration fromEvento(EventoEntity evento) {
        return defaultForEvento(evento);
    }

    public static EventConfiguration defaultForEvento(EventoEntity evento) {
        return EventConfiguration.builder()
                .evento(evento)
                .pagosActivo(evento != null && evento.isRequierePagos())
                .viajesActivo(evento != null && evento.isRequiereViajes())
                .hotelesActivo(evento != null && evento.isRequiereHoteles())
                .gruposActivo(evento != null && evento.isRequiereGrupos())
                .fotochecksActivo(evento != null && evento.isRequiereFotochecks())
                .boletosActivo(evento != null && evento.isRequiereBoletos())
                .notificacionesActivo(evento != null && evento.isRequiereNotificaciones())
                .checkinActivo(evento != null && evento.isRequiereCheckin())
                .build();
    }
}
