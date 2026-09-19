package com.goodNews.genesis.modulos.eventos.entities;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.UUID;

@Data
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "eventos", schema = "public")
public class EventoEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 100)
    private String slug; // Ej: "campamento-2026"

    @Column(nullable = false, length = 100)
    private String nombre;

    @Column(columnDefinition = "TEXT")
    private String descripcion;

    @Column(name = "fecha_inicio", nullable = false)
    private LocalDate fechaInicio;

    @Column(name = "fecha_fin", nullable = false)
    private LocalDate fechaFin;

    // Configuración de módulos para este evento
    @Column(name = "requiere_pagos", nullable = false)
    private boolean requierePagos = true;

    @Column(name = "requiere_viajes", nullable = false)
    private boolean requiereViajes = true;
    
    @Column(name = "requiere_hoteles", nullable = false)
    private boolean requiereHoteles = true;
    
    @Column(name = "requiere_grupos", nullable = false)
    private boolean requiereGrupos = true;

    @Column(name = "requiere_boletos", nullable = false)
    private boolean requiereBoletos = true;

    @Column(name = "requiere_correos", nullable = false)
    private boolean requiereCorreos = true;

    // Identificador del schema PostgreSQL de este evento
    @Column(name = "tenant_id", nullable = false, unique = true, length = 100)
    private String tenantId;

    @Column(name = "activo", nullable = false)
    private boolean activo = true;

    /**
     * Organizador que creó y gestiona este evento.
     * Rol ORGANIZADOR o SUPER_ADMIN — referencia a public.usuarios.
     * Puede ser null si fue creado directamente por un SUPER_ADMIN sin asignar.
     */
    @Column(name = "organizador_id")
    private UUID organizadorId;

}
