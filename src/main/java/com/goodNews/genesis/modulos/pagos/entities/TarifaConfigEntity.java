package com.goodNews.genesis.modulos.pagos.entities;

import com.goodNews.genesis.shared.enums.MonedasEnum;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Data
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "configuracion_tarifa")
public class TarifaConfigEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "monto", precision = 12, scale = 2, nullable = false)
    private BigDecimal monto;

    @Column(name = "fecha_inicio", nullable = false)
    private LocalDate fechaInicio;

    @Column(name = "fecha_fin", nullable = false)
    private LocalDate fechaFin;

    @Enumerated(EnumType.STRING)
    @Column(name = "codigo_moneda", length = 3, nullable = false)
    private MonedasEnum codigoMoneda;

    @Column(name = "categoria", length = 30, nullable = false)
    private String categoria = "GENERAL";

    @Column(name = "descripcion", columnDefinition = "TEXT")
    private String descripcion;
}