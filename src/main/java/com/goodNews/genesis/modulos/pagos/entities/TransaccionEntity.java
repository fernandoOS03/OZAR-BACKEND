package com.goodNews.genesis.modulos.pagos.entities;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "transacciones")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TransaccionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "fecha_registro", nullable = false, updatable = false)
    private LocalDateTime fechaRegistro;

    /**
     * Monto del movimiento. Siempre positivo — el campo `tipo` indica la dirección.
     * Tipo NUMERIC(12,2) en BD — BigDecimal garantiza exactitud decimal en Java.
     * NO usar Double/Float para valores monetarios.
     */
    @Column(name = "monto", precision = 12, scale = 2, nullable = false)
    private BigDecimal monto;

    /**
     * Código de moneda ISO-4217 (3 caracteres): PEN, USD, EUR, etc.
     * Columna renombrada de tipo_moneda → codigo_moneda en migración V14.
     */
    @Column(name = "codigo_moneda", length = 3, nullable = false)
    private String codigoMoneda;

    /**
     * Tipo de movimiento financiero.
     * ABONO    — el participante pagó (ingreso).
     * DEVOLUCION — se regresó dinero al participante (egreso).
     * AJUSTE   — corrección manual por el administrador.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "tipo", length = 20, nullable = false)
    private TipoTransaccionEnum tipo = TipoTransaccionEnum.ABONO;

    /**
     * Notas opcionales del administrador (ej: "Transferencia BCP #1234567").
     */
    @Column(name = "notas", columnDefinition = "TEXT")
    private String notas;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cuenta_pago_id", referencedColumnName = "id", nullable = false)
    private AccountPayEntity accountPay;

    @PrePersist
    public void onCreate() {
        if (this.fechaRegistro == null) {
            this.fechaRegistro = LocalDateTime.now();
        }
        if (this.tipo == null) {
            this.tipo = TipoTransaccionEnum.ABONO;
        }
    }
}
