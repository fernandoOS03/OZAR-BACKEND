package com.goodNews.genesis.modulos.grupos.entities;

import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "grupos")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GrupoEntity {

    // ==========================================
    // 1. IDENTIFICADOR Y CAMPOS DE BASE DE DATOS
    // ==========================================

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @NotBlank
    @Column(length = 100, nullable = false)
    private String nombre;

    @NotNull
    @Column(length = 20, nullable = false)
    private String genero;

    @NotNull
    @Column(name = "edad_minima", nullable = false)
    private Integer edadMinima;

    @NotNull
    @Column(name = "edad_maxima", nullable = false)
    private Integer edadMaxima;

    @NotNull
    @Column(name = "capacidad_max", nullable = false)
    @Builder.Default
    private Integer capacidadMax = 5;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "criterios_dinamicos", columnDefinition = "jsonb")
    @Builder.Default
    private Map<String, Object> criteriosDinamicos = new HashMap<>();

    // ==========================================
    // 2. RELACIONES JPA
    // ==========================================

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "maestro_id")
    @ToString.Exclude
    private ParticipantsEntity maestro;

    // Relación inversa: todos los participantes cuyo grupo_id apunta aquí.
    @OneToMany(mappedBy = "grupo", fetch = FetchType.LAZY)
    @ToString.Exclude
    @Builder.Default
    private List<ParticipantsEntity> participantes = new ArrayList<>();
}
