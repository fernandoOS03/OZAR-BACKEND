package com.goodNews.genesis.modulos.pagos.entities;

import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.shared.enums.EstadoPagoEnum;
import com.goodNews.genesis.shared.enums.MonedasEnum;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Data
@AllArgsConstructor
@NoArgsConstructor
@Table(name = "cuenta_pago")
public class AccountPayEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @Column(name = "tarifa_congelada", precision = 12, scale = 2, nullable = false)
    private BigDecimal tarifaCongelada;

    @Column(name = "total_abonado", precision = 12, scale = 2, nullable = false)
    private BigDecimal totalAbonado = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "codigo_moneda", length = 3, nullable = false)
    private MonedasEnum codigoMoneda;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado_pago", length = 30)
    private EstadoPagoEnum estado;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "participante_id", referencedColumnName = "id")
    private ParticipantsEntity participante;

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
        if (this.version == null) {
            this.version = 0L;
        }
    }

    public BigDecimal getSaldoPendiente() {
        if (tarifaCongelada == null) return BigDecimal.ZERO;
        return tarifaCongelada.subtract(totalAbonado != null ? totalAbonado : BigDecimal.ZERO);
    }
}