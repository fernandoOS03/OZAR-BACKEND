package com.zendov.modulos.notificaciones.entities;

import java.time.LocalDateTime;
import java.util.UUID;

import com.zendov.modulos.notificaciones.enums.EstadoEnvioNotificacionEnum;
import com.zendov.shared.enums.CanalNotificacionEnum;
import com.zendov.shared.enums.TipoDisparadorEnum;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "log_notificaciones")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LogNotificacionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "participante_id", nullable = false)
    private UUID participanteId;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_disparador", nullable = false, length = 50)
    private TipoDisparadorEnum tipoDisparador;

    @Enumerated(EnumType.STRING)
    @Column(name = "canal", nullable = false, length = 30)
    @Builder.Default
    private CanalNotificacionEnum canal = CanalNotificacionEnum.EMAIL;

    @Column(name = "destinatario", nullable = false, length = 255)
    private String destinatario;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado_envio", nullable = false, length = 20)
    @Builder.Default
    private EstadoEnvioNotificacionEnum estadoEnvio = EstadoEnvioNotificacionEnum.PENDIENTE;

    @Column(name = "intentos", nullable = false)
    @Builder.Default
    private int intentos = 1;

    @Column(name = "error_detalle", columnDefinition = "TEXT")
    private String errorDetalle;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "sent_at")
    private LocalDateTime sentAt;

    @PrePersist
    public void prePersist() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
        if (this.intentos <= 0) {
            this.intentos = 1;
        }
        if (this.canal == null) {
            this.canal = CanalNotificacionEnum.EMAIL;
        }
        if (this.estadoEnvio == null) {
            this.estadoEnvio = EstadoEnvioNotificacionEnum.PENDIENTE;
        }
    }
}
