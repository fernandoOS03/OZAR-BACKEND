package com.goodNews.genesis.modulos.notificaciones.entities;

import java.time.LocalDateTime;
import java.util.UUID;

import com.goodNews.genesis.shared.enums.CanalNotificacionEnum;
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

@Entity
@Table(name = "plantillas_notificacion")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlantillaNotificacionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_disparador", nullable = false, length = 50)
    private TipoDisparadorEnum tipoDisparador;

    @Enumerated(EnumType.STRING)
    @Column(name = "canal_notificacion", nullable = false, length = 30)
    @Builder.Default
    private CanalNotificacionEnum canalNotificacion = CanalNotificacionEnum.EMAIL;

    @Column(nullable = false)
    @Builder.Default
    private Boolean activa = true;

    @Column(columnDefinition = "TEXT")
    private String asunto;

    @Column(name = "cuerpo_html", columnDefinition = "TEXT")
    private String cuerpo;

    @Column(name = "incluir_resumen", nullable = false)
    @Builder.Default
    private Boolean incluirResumen = false;

    @Column(name = "incluir_pautas", nullable = false)
    @Builder.Default
    private Boolean incluirPautas = false;

    @Column(name = "texto_pautas", columnDefinition = "TEXT")
    private String textoPautas;

    @Column(name = "adjuntar_boleto", nullable = false)
    @Builder.Default
    private Boolean adjuntarBoleto = false;

    @Column(name = "incluir_enlace_boleto", nullable = false)
    @Builder.Default
    private Boolean incluirEnlaceBoleto = true;

    @Column(name = "fecha_actualizacion")
    private LocalDateTime fechaActualizacion;

    @PrePersist
    @PreUpdate
    public void onUpdate() {
        this.fechaActualizacion = LocalDateTime.now();
    }

    public String getCuerpoHtml() {
        return this.cuerpo;
    }

    public void setCuerpoHtml(String cuerpoHtml) {
        this.cuerpo = cuerpoHtml;
    }
}
