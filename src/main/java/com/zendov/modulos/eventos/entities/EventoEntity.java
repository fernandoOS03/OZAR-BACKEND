package com.zendov.modulos.eventos.entities;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.fasterxml.jackson.databind.JsonNode;
import com.zendov.modulos.eventos.enums.EstadoEvento;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "eventos", schema = "public")
public class EventoEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 100)
    private String slug;

    @Column(nullable = false, length = 100)
    private String nombre;

    @Column(name = "tenant_id", nullable = false, unique = true, length = 100)
    private String tenantId;

    @Column(name = "activo", nullable = false)
    @Builder.Default
    private boolean activo = true;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado_evento", nullable = false, length = 20)
    @Builder.Default
    private EstadoEvento estadoEvento = EstadoEvento.ACTIVO;

    @Column(name = "finalizado_at")
    private OffsetDateTime finalizadoAt;

    public boolean isFinalizado() {
        return EstadoEvento.FINALIZADO.equals(this.estadoEvento);
    }

    @Column(name = "organizador_id")
    private UUID organizadorId;

    @Column(name = "banner_url", length = 1000)
    private String bannerUrl;

    @OneToOne(mappedBy = "evento", cascade = CascadeType.ALL, fetch = FetchType.LAZY, orphanRemoval = true)
    private EventConfiguration configuration;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "form_config", columnDefinition = "jsonb")
    private JsonNode formConfig;

    public void setConfiguration(EventConfiguration configuration) {
        this.configuration = configuration;
        if (configuration != null && configuration.getEvento() != this) {
            configuration.setEvento(this);
        }
    }

    public EventConfiguration getOrCreateConfiguration() {
        if (this.configuration == null) {
            this.configuration = EventConfiguration.builder()
                    .evento(this)
                    .pagosActivo(false)
                    .viajesActivo(false)
                    .hotelesActivo(false)
                    .gruposActivo(false)
                    .fotochecksActivo(false)
                    .boletosActivo(false)
                    .notificacionesActivo(false)
                    .checkinActivo(false)
                    .build();
        }
        return this.configuration;
    }

    public boolean isRequierePagos() {
        return getOrCreateConfiguration().isPagosActivo();
    }

    public void setRequierePagos(boolean requierePagos) {
        getOrCreateConfiguration().setPagosActivo(requierePagos);
    }

    public boolean isRequiereViajes() {
        return getOrCreateConfiguration().isViajesActivo();
    }

    public void setRequiereViajes(boolean requiereViajes) {
        getOrCreateConfiguration().setViajesActivo(requiereViajes);
    }

    public boolean isRequiereHoteles() {
        return getOrCreateConfiguration().isHotelesActivo();
    }

    public void setRequiereHoteles(boolean requiereHoteles) {
        getOrCreateConfiguration().setHotelesActivo(requiereHoteles);
    }

    public boolean isRequiereGrupos() {
        return getOrCreateConfiguration().isGruposActivo();
    }

    public void setRequiereGrupos(boolean requiereGrupos) {
        getOrCreateConfiguration().setGruposActivo(requiereGrupos);
    }

    public boolean isRequiereBoletos() {
        return getOrCreateConfiguration().isBoletosActivo();
    }

    public void setRequiereBoletos(boolean requiereBoletos) {
        getOrCreateConfiguration().setBoletosActivo(requiereBoletos);
    }

    public boolean isRequiereNotificaciones() {
        return getOrCreateConfiguration().isNotificacionesActivo();
    }

    public void setRequiereNotificaciones(boolean requiereNotificaciones) {
        getOrCreateConfiguration().setNotificacionesActivo(requiereNotificaciones);
    }

    public boolean isRequiereFotochecks() {
        return getOrCreateConfiguration().isFotochecksActivo();
    }

    public void setRequiereFotochecks(boolean requiereFotochecks) {
        getOrCreateConfiguration().setFotochecksActivo(requiereFotochecks);
    }

    public boolean isRequiereCorreos() {
        return isRequiereNotificaciones();
    }

    public void setRequiereCorreos(boolean requiereCorreos) {
        setRequiereNotificaciones(requiereCorreos);
    }

    public boolean isRequiereCheckin() {
        return getOrCreateConfiguration().isCheckinActivo();
    }

    public void setRequiereCheckin(boolean requiereCheckin) {
        getOrCreateConfiguration().setCheckinActivo(requiereCheckin);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        EventoEntity that = (EventoEntity) o;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}