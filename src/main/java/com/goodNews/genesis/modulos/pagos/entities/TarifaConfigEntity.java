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

    /**
     * Monto de la tarifa para esta categoría y período.
     * Tipo NUMERIC(12,2) en BD — BigDecimal garantiza exactitud decimal en Java.
     * NOT NULL — una tarifa siempre tiene monto (puede ser 0 si es gratuita).
     */
    @Column(name = "monto", precision = 12, scale = 2, nullable = false)
    private BigDecimal monto;

    @Column(name = "fecha_inicio", nullable = false)
    private LocalDate fechaInicio;

    @Column(name = "fecha_fin", nullable = false)
    private LocalDate fechaFin;

    /**
     * Código de moneda ISO-4217 (PEN, USD, EUR...).
     * Columna renombrada de moneda → codigo_moneda en migración V14.
     * El admin elige la moneda al configurar el evento.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "codigo_moneda", length = 3, nullable = false)
    private MonedasEnum codigoMoneda;

    /**
     * Categoría del participante a la que aplica esta tarifa.
     * Ejemplos: GENERAL, ADULTO, NIÑO, VIP, STAFF_INVITADO.
     * El constraint UNIQUE (fecha_inicio, fecha_fin, categoria) en BD
     * previene solapamientos dentro de la misma categoría.
     */
    @Column(name = "categoria", length = 30, nullable = false)
    private String categoria = "GENERAL";

    /**
     * Descripción opcional visible al participante (ej: "Precio early bird").
     */
    @Column(name = "descripcion", columnDefinition = "TEXT")
    private String descripcion;
}
