package com.goodNews.genesis.modulos.scanner.entities;

import java.util.UUID;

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
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "staff", schema = "public")
public class StaffEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "documento_identidad", nullable = false, length = 50)
    private String documentoIdentidad;

    /**
     * IMPORTANTE: nunca retornar este campo en los DTOs de respuesta.
     */
    @Column(name = "pin_acceso", nullable = false)
    private String pinAcceso;

    @Column(name = "nombre_completo", nullable = false, length = 150)
    private String nombreCompleto;

    @Column(name = "pin_plano", length = 50)
    private String pinPlano;

    /**
     * Relación explícita con EventoEntity.
     * Se usa EAGER para garantizar que el evento esté disponible
     * en el contexto de autenticación sin necesidad de un fetch adicional.
     */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "evento_id", nullable = false)
    private EventoEntity evento;

    @Column(name = "estado_activo", nullable = false)
    private Boolean estadoActivo = true;
}
