package com.goodNews.genesis.modulos.hoteles.entities;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.shared.enums.TipoHabitacionEnum;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

@Entity
@Table(name = "habitaciones")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class HabitacionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "hotel_id", nullable = false)
    @ToString.Exclude
    private HotelEntity hotel;

    @NotBlank
    @Column(length = 20, nullable = false)
    private String numero;

    @NotNull
    @Column(name = "capacidad_max", nullable = false)
    private Integer capacidadMax = 2;

    @Column(length = 20)
    private String genero; // MASCULINO, FEMENINO, MIXTO (Opcional si es FAMILIAR o si hay reglas)

    @Column(name = "edad_minima")
    private Integer edadMinima;

    @Column(name = "edad_maxima")
    private Integer edadMaxima;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "criterios_dinamicos", columnDefinition = "jsonb")
    private Map<String, Object> criteriosDinamicos = new HashMap<>();

    // Relación inversa: participantes hospedados en esta habitación.
    @OneToMany(mappedBy = "habitacion", fetch = FetchType.LAZY)
    @ToString.Exclude
    private List<ParticipantsEntity> participantes = new ArrayList<>();
}
