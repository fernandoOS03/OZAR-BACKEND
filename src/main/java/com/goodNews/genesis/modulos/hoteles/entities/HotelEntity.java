package com.goodNews.genesis.modulos.hoteles.entities;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "hoteles")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HotelEntity {

    // ==========================================
    // 1. IDENTIFICADOR Y CAMPOS DE BASE DE DATOS
    // ==========================================

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @NotBlank
    @Column(length = 150, nullable = false)
    private String nombre;

    @Column(length = 250)
    private String direccion;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    // ==========================================
    // 2. RELACIONES JPA
    // ==========================================

    @OneToMany(mappedBy = "hotel", cascade = CascadeType.ALL, fetch = FetchType.EAGER, orphanRemoval = true)
    @ToString.Exclude
    @Builder.Default
    private List<HabitacionEntity> habitaciones = new ArrayList<>();

    // ==========================================
    // 3. CICLO DE VIDA JPA (Lifecycle Callbacks)
    // ==========================================

    @PrePersist
    public void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
