package com.goodNews.genesis.modulos.correos.entities;

import com.goodNews.genesis.shared.enums.TipoDisparadorEnum;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "plantillas_correo")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlantillaCorreoEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_disparador", nullable = false, unique = true, length = 50)
    private TipoDisparadorEnum tipoDisparador;

    @Column(nullable = false)
    @Builder.Default
    private Boolean activa = true;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String asunto;

    @Column(name = "cuerpo_html", nullable = false, columnDefinition = "TEXT")
    private String cuerpoHtml;

    @Column(name = "incluir_resumen", nullable = false)
    @Builder.Default
    private Boolean incluirResumen = false;

    @Column(name = "incluir_pautas", nullable = false)
    @Builder.Default
    private Boolean incluirPautas = false;

    @Column(name = "texto_pautas", columnDefinition = "TEXT")
    private String textoPautas;

    @Column(name = "fecha_actualizacion")
    private LocalDateTime fechaActualizacion;

    @PrePersist
    @PreUpdate
    public void onUpdate() {
        this.fechaActualizacion = LocalDateTime.now();
    }
}