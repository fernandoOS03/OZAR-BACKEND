package com.goodNews.genesis.modulos.hoteles.entities;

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
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(
    name = "habitaciones",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uq_habitacion_numero_hotel",
            columnNames = {"hotel_id", "numero"}
        )
    }
)
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HabitacionEntity {

    // ==========================================
    // 1. IDENTIFICADOR Y CAMPOS DE BASE DE DATOS
    // ==========================================

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @NotBlank
    @Column(length = 50, nullable = false)
    private String numero;

    @Column(length = 50)
    private String tipo;

    @NotNull
    @Column(name = "capacidad_max", nullable = false)
    @Builder.Default
    private Integer capacidadMax = 2;

    @Column(length = 20)
    private String genero; // MASCULINO, FEMENINO, MIXTO

    @Column(name = "edad_minima")
    private Integer edadMinima;

    @Column(name = "edad_maxima")
    private Integer edadMaxima;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "criterios_dinamicos", columnDefinition = "jsonb")
    @Builder.Default
    private Map<String, Object> criteriosDinamicos = new HashMap<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    // ==========================================
    // 2. RELACIONES JPA
    // ==========================================

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "hotel_id", nullable = false)
    @ToString.Exclude
    private HotelEntity hotel;

    @OneToMany(mappedBy = "habitacion", fetch = FetchType.LAZY)
    @ToString.Exclude
    @Builder.Default
    private List<ParticipantsEntity> participantes = new ArrayList<>();

    // ==========================================
    // 3. CICLO DE VIDA JPA (Lifecycle Callbacks)
    // ==========================================

    @PrePersist
    public void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    // ==========================================
    // 4. MÉTODOS DE NEGOCIO
    // ==========================================

    /**
     * Calcula la ocupación actual en memoria.
     */
    public int getOcupacionActual() {
        return participantes != null ? participantes.size() : 0;
    }

    /**
     * Retorna true si la habitación tiene al menos un lugar disponible.
     */
    public boolean tieneCapacidad() {
        return getOcupacionActual() < capacidadMax;
    }
}
