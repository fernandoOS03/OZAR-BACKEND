package com.zendov.modulos.hoteles.entities;

import com.zendov.modulos.participantes.entities.ParticipantsEntity;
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
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "habitaciones", uniqueConstraints = {
        @UniqueConstraint(name = "uq_habitacion_numero_hotel", columnNames = { "hotel_id", "numero" })
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HabitacionEntity {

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
    private String genero;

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

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "hotel_id", nullable = false)
    private HotelEntity hotel;

    @OneToMany(mappedBy = "habitacion", fetch = FetchType.LAZY)
    @Builder.Default
    private List<ParticipantsEntity> participantes = new ArrayList<>();

    @PrePersist
    public void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    public int getOcupacionActual() {
        return participantes != null ? participantes.size() : 0;
    }

    public boolean tieneCapacidad() {
        return getOcupacionActual() < capacidadMax;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        HabitacionEntity that = (HabitacionEntity) o;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}