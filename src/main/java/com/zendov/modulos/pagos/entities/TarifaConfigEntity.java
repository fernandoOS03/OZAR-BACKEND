package com.zendov.modulos.pagos.entities;

import com.zendov.shared.enums.MonedasEnum;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import com.zendov.modulos.pagos.models.CondicionTarifa;

@Entity
@Data
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "configuracion_tarifa")
public class TarifaConfigEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "precios", columnDefinition = "jsonb", nullable = false)
    private java.util.Map<MonedasEnum, BigDecimal> precios = new java.util.HashMap<>();

    @Column(name = "fecha_inicio", nullable = false)
    private LocalDate fechaInicio;

    @Column(name = "fecha_fin", nullable = false)
    private LocalDate fechaFin;

    @Column(name = "nombre", length = 100, nullable = false)
    private String nombre;

    @Column(name = "es_tarifa_base", nullable = false)
    private boolean esTarifaBase = false;

    @Column(name = "prioridad")
    private Integer prioridad = 0;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "reglas_condicionales", columnDefinition = "jsonb")
    private java.util.List<CondicionTarifa> reglasCondicionales;

    @Column(name = "descripcion", columnDefinition = "TEXT")
    private String descripcion;
}