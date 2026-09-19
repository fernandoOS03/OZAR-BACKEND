package com.goodNews.genesis.modulos.formularios.services;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.goodNews.genesis.core.exceptions.BadRequestException;
import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.core.multitenancy.TenantContext;
import com.goodNews.genesis.modulos.formularios.dtos.FormularioCampoRequestDTO;
import com.goodNews.genesis.modulos.formularios.dtos.FormularioCampoResponseDTO;
import com.goodNews.genesis.modulos.formularios.entities.FormularioCampoEntity;
import com.goodNews.genesis.modulos.formularios.entities.PlantillaCampoEntity;
import com.goodNews.genesis.modulos.formularios.repositories.FormularioCampoRepository;
import com.goodNews.genesis.modulos.formularios.repositories.PlantillaCampoRepository;
import com.goodNews.genesis.modulos.formularios.enums.TipoCampoEnum;

import com.fasterxml.jackson.databind.JsonNode;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class FormularioCampoService {

    private final FormularioCampoRepository repository;
    private final PlantillaCampoRepository plantillaRepository;

    /**
     * Valida que exista un tenant activo en el contexto del request.
     * Los campos del formulario viven en el schema del evento (tenant), no en public.
     */
    private void requireTenantContext() {
        String tenant = TenantContext.getCurrentTenant();
        if (tenant == null || tenant.isBlank() || TenantContext.DEFAULT_TENANT.equalsIgnoreCase(tenant)) {
            throw new BadRequestException(
                "Se requiere el header 'X-Tenant-ID' para operar con campos del formulario. " +
                "Los campos pertenecen al schema del evento, no al schema global."
            );
        }
    }

    /**
     * Lista todos los campos del formulario del evento actual (tenant).
     * No necesita eventoId — el schema del tenant ES el evento.
     */
    public List<FormularioCampoResponseDTO> listarCampos() {
        requireTenantContext();
        return repository.findAllByOrderByOrdenAsc().stream()
                .map(FormularioCampoResponseDTO::new)
                .toList();
    }

    /**
     * Crea en el formulario del evento todos los campos de la plantilla de un
     * módulo
     * (ej: VIAJES). Los campos cuya llave ya existe se omiten (idempotente).
     */
    public List<FormularioCampoResponseDTO> crearDesdePlantilla(String modulo) {
        requireTenantContext();
        String moduloNormalizado = (modulo == null ? "" : modulo).trim().toUpperCase();
        List<PlantillaCampoEntity> plantillas = plantillaRepository.findByModuloOrderByOrdenAsc(moduloNormalizado);
        if (plantillas.isEmpty()) {
            throw new BadRequestException("El módulo '" + modulo + "' no tiene plantillas disponibles.");
        }

        int siguienteOrden = 1;
        FormularioCampoEntity ultimo = repository.findTopByOrderByOrdenDesc();
        if (ultimo != null) {
            siguienteOrden = ultimo.getOrden() + 1;
        }

        List<FormularioCampoResponseDTO> creados = new ArrayList<>();
        for (PlantillaCampoEntity plantilla : plantillas) {
            if (repository.existsByLlave(plantilla.getLlave())) {
                continue; // Idempotente: no duplicar
            }

            FormularioCampoEntity entity = new FormularioCampoEntity();
            entity.setLlave(plantilla.getLlave());
            entity.setEtiqueta(plantilla.getEtiqueta());
            entity.setTipo(plantilla.getTipo());
            entity.setRequerido(Boolean.TRUE.equals(plantilla.getRequerido()));
            entity.setOpciones(opcionesDePlantilla(plantilla.getOpciones()));
            entity.setOrden(siguienteOrden++);
            entity.setReglasValidacion(plantilla.getReglasValidacion());
            entity.setEsEsencial(false);

            creados.add(new FormularioCampoResponseDTO(repository.save(entity)));
        }

        log.info("Se crearon {} campos desde la plantilla '{}'.", creados.size(), moduloNormalizado);
        return creados;
    }

    /**
     * Convierte el JSON de opciones de una plantilla (array de strings) a
     * List<String>.
     */
    private List<String> opcionesDePlantilla(JsonNode opciones) {
        if (opciones == null || !opciones.isArray()) {
            return null;
        }
        List<String> lista = new ArrayList<>();
        opciones.forEach(nodo -> {
            if (nodo.isTextual()) {
                lista.add(nodo.asText());
            }
        });
        return lista.isEmpty() ? null : lista;
    }

    public FormularioCampoResponseDTO crearCampo(FormularioCampoRequestDTO dto) {
        requireTenantContext();
        if (repository.existsByLlave(dto.llave())) {
            throw new BadRequestException("Ya existe un campo con la llave: " + dto.llave() + " en este evento.");
        }

        validarOpcionesSegunTipo(dto.tipo(), dto.opciones(), dto.reglasValidacion());

        FormularioCampoEntity entity = new FormularioCampoEntity();
        entity.setLlave(dto.llave());
        entity.setEtiqueta(dto.etiqueta());
        entity.setTipo(dto.tipo());
        entity.setRequerido(dto.requerido());
        entity.setOpciones(dto.opciones());
        entity.setOrden(dto.orden());
        entity.setReglasValidacion(dto.reglasValidacion());
        entity.setEsEsencial(false);

        FormularioCampoEntity guardado = repository.save(entity);
        return new FormularioCampoResponseDTO(guardado);
    }

    public FormularioCampoResponseDTO actualizarCampo(UUID id, FormularioCampoRequestDTO dto) {
        FormularioCampoEntity entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Campo no encontrado"));

        validarOpcionesSegunTipo(dto.tipo(), dto.opciones(), dto.reglasValidacion());

        if (!entity.getLlave().equals(dto.llave()) && repository.existsByLlave(dto.llave())) {
            throw new BadRequestException("Ya existe un campo con la llave: " + dto.llave() + " en este evento.");
        }
        entity.setLlave(dto.llave());
        entity.setTipo(dto.tipo());
        entity.setEtiqueta(dto.etiqueta());
        entity.setRequerido(dto.requerido());
        entity.setOpciones(dto.opciones());
        entity.setOrden(dto.orden());
        entity.setReglasValidacion(dto.reglasValidacion());

        FormularioCampoEntity actualizado = repository.save(entity);
        return new FormularioCampoResponseDTO(actualizado);
    }

    /**
     * Reordena los campos según el orden de los ids recibidos (drag & drop del
     * admin).
     * Los ids que no existen se ignoran.
     */
    public void reordenarCampos(List<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        int orden = 1;
        for (UUID id : ids) {
            Optional<FormularioCampoEntity> opt = repository.findById(id);
            if (opt.isPresent()) {
                opt.get().setOrden(orden++);
                repository.save(opt.get());
            }
        }
    }

    public void eliminarCampo(UUID id) {
        FormularioCampoEntity entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Campo no encontrado"));

        repository.delete(entity);
        log.info("Campo dinámico '{}' eliminado.", entity.getLlave());
    }

    private static final Set<String> DATASOURCES_VALIDOS = Set.of("COUNTRIES", "TIPOS_DOCUMENTO",
            "DOCUMENTO");

    private void validarOpcionesSegunTipo(TipoCampoEnum tipo, List<String> opciones,
            JsonNode reglasValidacion) {
        if (reglasValidacion != null && reglasValidacion.has("dataSource")) {
            String dataSource = reglasValidacion.get("dataSource").asText();
            if (!DATASOURCES_VALIDOS.contains(dataSource)) {
                throw new BadRequestException("El dataSource '" + dataSource + "' no es válido.");
            }
            // El catálogo provee las opciones; no se exigen opciones manuales
            return;
        }

        if (tipo == TipoCampoEnum.SELECT || tipo == TipoCampoEnum.RADIO) {
            if (opciones == null || opciones.isEmpty()) {
                throw new BadRequestException("Los campos de tipo SELECT o RADIO deben tener al menos una opción.");
            }
        }
    }
}
