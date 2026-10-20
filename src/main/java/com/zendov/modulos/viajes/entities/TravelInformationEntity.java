package com.zendov.modulos.viajes.entities;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.viajes.enums.MedTransporteEnum;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "informacion_viaje")
@Getter
@Setter
public class TravelInformationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "participante_id", referencedColumnName = "id")
    private ParticipantsEntity participante;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_transporte", length = 20)
    private MedTransporteEnum tipoTransporte;

    @Column(name = "empresa_transporte", length = 60)
    private String empresaTransporte;

    @Column(name = "nro_vuelo", length = 20)
    private String nroVuelo;

    @Column(name = "lugar_llegada", length = 100)
    private String lugarLlegada;

    @Column(name = "fecha_llegada")
    private LocalDateTime fechaLlegada;

    @Column(name = "fecha_ida")
    private LocalDateTime fechaIda;

    @Column(name = "foto_boleto_url", columnDefinition = "TEXT")
    private String boletoUrl;

    public TravelInformationEntity() {
    }

    public TravelInformationEntity(UUID id, ParticipantsEntity participante, MedTransporteEnum tipoTransporte,
            String empresaTransporte, String nroVuelo, String lugarLlegada,
            LocalDateTime fechaLlegada, LocalDateTime fechaIda, String boletoUrl) {
        this.id = id;
        this.participante = participante;
        this.tipoTransporte = tipoTransporte;
        this.empresaTransporte = empresaTransporte;
        this.nroVuelo = nroVuelo;
        this.lugarLlegada = lugarLlegada;
        this.fechaLlegada = fechaLlegada;
        this.fechaIda = fechaIda;
        this.boletoUrl = boletoUrl;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        TravelInformationEntity that = (TravelInformationEntity) o;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
