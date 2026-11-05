package com.zendov.modulos.pagos.entities;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

import com.zendov.modulos.pagos.enums.TipoTransaccionEnum;
import com.zendov.shared.enums.MetodoPagoEnum;

@Entity
@Table(name = "transacciones")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class TransaccionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "fecha_registro", nullable = false, updatable = false)
    private LocalDateTime fechaRegistro;

    @Column(name = "monto", precision = 12, scale = 2, nullable = false)
    private BigDecimal monto;

    @Column(name = "codigo_moneda", length = 3, nullable = false)
    private String codigoMoneda;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo", length = 20, nullable = false)
    private TipoTransaccionEnum tipo = TipoTransaccionEnum.ABONO;

    @Enumerated(EnumType.STRING)
    @Column(name = "metodo_pago", length = 30)
    private MetodoPagoEnum metodoPago;

    @Column(name = "entidad_financiera", length = 100)
    private String entidadFinanciera;

    @Column(name = "numero_operacion", length = 100)
    private String numeroOperacion;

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
