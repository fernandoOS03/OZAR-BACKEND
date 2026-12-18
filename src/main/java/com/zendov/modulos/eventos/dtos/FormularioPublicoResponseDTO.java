package com.zendov.modulos.eventos.dtos;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;

import com.zendov.modulos.formularios.dtos.FormularioCampoResponseDTO;

/**
 * Respuesta del endpoint público que el participante usa para pintar el
 * formulario.
 *
 * <p>
 * Aquí conviven las dos mitades que antes vivían separadas: las preguntas
 * (que salen de `campos_formulario`, dentro del schema del tenant) y la
 * configuración visual (que sale de `eventos.form_config`, en el schema
 * global).
 * Se entregan juntas porque el participante necesita las dos para renderizar y
 * no debe estar armando el schema por su cuenta.
 *
 * @param eventoId Id del evento, para que el frontend pueda correlacionar.
 * @param slug     Slug con el que se pidió.
 * @param campos   Preguntas ordenadas por su campo `orden`. Lista vacía si el
 *                 evento todavía no tiene formulario configurado.
 * @param config   Configuración visual. {@code null} si nunca se guardó.
 * @param bannerUrl URL de la imagen/banner del evento.
 * @param nombre   Nombre del evento.
 */
public record FormularioPublicoResponseDTO(
                UUID eventoId,
                String slug,
                List<FormularioCampoResponseDTO> campos,
                JsonNode config,
                String bannerUrl,
                String nombre,
                String estadoEvento) {

        public FormularioPublicoResponseDTO(
                        UUID eventoId,
                        String slug,
                        List<FormularioCampoResponseDTO> campos,
                        JsonNode config,
                        String bannerUrl,
                        String nombre) {
                this(eventoId, slug, campos, config, bannerUrl, nombre, "ACTIVO");
        }

        public FormularioPublicoResponseDTO(
                        UUID eventoId,
                        String slug,
                        List<FormularioCampoResponseDTO> campos,
                        JsonNode config) {
                this(eventoId, slug, campos, config, null, null, "ACTIVO");
        }
}