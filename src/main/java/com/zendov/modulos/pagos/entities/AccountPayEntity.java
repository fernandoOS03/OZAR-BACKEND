package com.zendov.modulos.pagos.entities;

import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.shared.enums.EstadoPagoEnum;
import com.zendov.shared.enums.MonedasEnum;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Entity
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Table(name = "cuenta_pago")
public class AccountPayEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Version
    @Column(name = "version")
    private Long version;

    @Column(name = "tarifa_estimada", precision = 12, scale = 2)
    private BigDecimal tarifaEstimada;

    @Column(name = "tarifa_congelada", precision = 12, scale = 2)
    private BigDecimal tarifaCongelada;

    @Column(name = "total_abonado", precision = 12, scale = 2, nullable = false)
    private BigDecimal totalAbonado = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "codigo_moneda", length = 3)
    private MonedasEnum codigoMoneda = MonedasEnum.USD;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado_pago", length = 30)
    private EstadoPagoEnum estado;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "participante_id", referencedColumnName = "id")
    private ParticipantsEntity participante;

    @BatchSize(size = 50)
    @OneToMany(mappedBy = "accountPay", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    private List<TransaccionEntity> transacciones = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    public void onCreate() {
        this.createdAt = LocalDateTime.now();
        if (this.estado == null) {
            this.estado = EstadoPagoEnum.PENDIENTE;
        }
        if (this.totalAbonado == null) {
            this.totalAbonado = BigDecimal.ZERO;
        }
        if (this.codigoMoneda == null) {
            this.codigoMoneda = MonedasEnum.USD;
        }
    }

    public BigDecimal getTarifaAplicable() {
        if (tarifaCongelada != null && tarifaCongelada.compareTo(BigDecimal.ZERO) > 0) {
            return tarifaCongelada;
        }
        if (tarifaEstimada != null && tarifaEstimada.compareTo(BigDecimal.ZERO) > 0) {
            return tarifaEstimada;
        }
        return BigDecimal.ZERO;
    }

    public BigDecimal getSaldoPendiente() {
        BigDecimal base = getTarifaAplicable();
        BigDecimal abonado = totalAbonado != null ? totalAbonado : BigDecimal.ZERO;
        BigDecimal saldo = base.subtract(abonado);
        return saldo.compareTo(BigDecimal.ZERO) < 0 ? BigDecimal.ZERO : saldo;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        AccountPayEntity that = (AccountPayEntity) o;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}