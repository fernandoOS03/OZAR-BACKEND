package com.goodNews.genesis.modulos.scanner.entities;

import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Builder
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "beneficios", schema = "public")
public class BeneficioEntity {

    // ==========================================
    // 1. IDENTIFICADOR Y CAMPOS DE BASE DE DATOS
    // ==========================================

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "nombre", nullable = false, length = 150)
    private String nombre;

    @Column(name = "orden", nullable = false)
    @Builder.Default
    private Integer orden = 0;

    @Column(name = "estado", nullable = false)
    @Builder.Default
    private Boolean estado = true;

    // ==========================================
    // 2. RELACIONES JPA
    // ==========================================

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "evento_id", nullable = false)
    private EventoEntity evento;
}
