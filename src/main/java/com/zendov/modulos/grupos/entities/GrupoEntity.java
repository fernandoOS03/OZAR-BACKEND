package com.zendov.modulos.grupos.entities;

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
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "grupos")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GrupoEntity {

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

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "maestro_id")
    private ParticipantsEntity maestro;

    @OneToMany(mappedBy = "grupo", fetch = FetchType.LAZY)
    @Builder.Default
    private Set<ParticipantsEntity> participantes = new LinkedHashSet<>();

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        GrupoEntity that = (GrupoEntity) o;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}