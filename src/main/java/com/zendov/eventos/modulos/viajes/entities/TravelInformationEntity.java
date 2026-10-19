package com.zendov.eventos.modulos.viajes.entities;

import java.time.LocalDateTime;
import java.util.UUID;

import com.zendov.eventos.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.eventos.modulos.viajes.enums.MedTransporteEnum;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "informacion_viaje")
public class TravelInformationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne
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

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public ParticipantsEntity getParticipante() {
        return participante;
    }

    public void setParticipante(ParticipantsEntity participante) {
        this.participante = participante;
    }

    public MedTransporteEnum getTipoTransporte() {
        return tipoTransporte;
    }

    public void setTipoTransporte(MedTransporteEnum tipoTransporte) {
        this.tipoTransporte = tipoTransporte;
    }

    public String getEmpresaTransporte() {
        return empresaTransporte;
    }

    public void setEmpresaTransporte(String empresaTransporte) {
        this.empresaTransporte = empresaTransporte;
    }

    public String getNroVuelo() {
        return nroVuelo;
    }

    public void setNroVuelo(String nroVuelo) {
        this.nroVuelo = nroVuelo;
    }

    public String getLugarLlegada() {
        return lugarLlegada;
    }

    public void setLugarLlegada(String lugarLlegada) {
        this.lugarLlegada = lugarLlegada;
    }

    public LocalDateTime getFechaLlegada() {
        return fechaLlegada;
    }

    public void setFechaLlegada(LocalDateTime fechaLlegada) {
        this.fechaLlegada = fechaLlegada;
    }

    public LocalDateTime getFechaIda() {
        return fechaIda;
    }

    public void setFechaIda(LocalDateTime fechaIda) {
        this.fechaIda = fechaIda;
    }

    public String getBoletoUrl() {
        return boletoUrl;
    }

    public void setBoletoUrl(String boletoUrl) {
        this.boletoUrl = boletoUrl;
    }
}
