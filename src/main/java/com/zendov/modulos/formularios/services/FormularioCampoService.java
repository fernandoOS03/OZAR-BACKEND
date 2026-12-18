package com.zendov.modulos.formularios.services;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.zendov.core.config.CacheConfig;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.modulos.formularios.dtos.FormularioCampoBulkItemDTO;
import com.zendov.modulos.formularios.dtos.FormularioCampoRequestDTO;
import com.zendov.modulos.formularios.dtos.FormularioCampoResponseDTO;
import com.zendov.modulos.formularios.entities.FormularioCampoEntity;
import com.zendov.modulos.formularios.entities.PlantillaCampoEntity;
import com.zendov.modulos.formularios.repositories.FormularioCampoRepository;
import com.zendov.modulos.formularios.repositories.PlantillaCampoRepository;
import com.zendov.modulos.formularios.enums.TipoCampoEnum;

import com.fasterxml.jackson.databind.JsonNode;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@Transactional
public class FormularioCampoService {

    private static final Pattern LLAVE_PATTERN = Pattern.compile("^[a-zA-Z0-9_]{1,50}$");
    private static final Pattern VALID_TENANT_ID = Pattern.compile("^evt_[a-z0-9_]{1,59}$");

    private final FormularioCampoRepository repository;
    private final PlantillaCampoRepository plantillaRepository;
    private final JdbcTemplate jdbcTemplate;

    public FormularioCampoService(
            FormularioCampoRepository repository,
            PlantillaCampoRepository plantillaRepository) {
        this(repository, plantillaRepository, null);
    }

    @Autowired
    public FormularioCampoService(
            FormularioCampoRepository repository,
            PlantillaCampoRepository plantillaRepository,
            JdbcTemplate jdbcTemplate) {
        this.repository = repository;
        this.plantillaRepository = plantillaRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    private void requireTenantContext() {
        String tenant = TenantContext.getCurrentTenant();
        if (tenant == null || tenant.isBlank() || TenantContext.DEFAULT_TENANT.equalsIgnoreCase(tenant)) {
            throw new BadRequestException(
                    "Se requiere el header 'X-Tenant-ID' para operar con campos del formulario. " +
                            "Los campos pertenecen al schema del evento, no al schema global.");
        }
    }

    private void validarLlave(String llave) {
        if (llave == null || !LLAVE_PATTERN.matcher(llave.trim()).matches()) {
            throw new BadRequestException("La llave '" + llave + "' no es válida. Debe contener entre 1 y 50 caracteres alfanuméricos o guión bajo.");
        }
    }

    @Cacheable(value = CacheConfig.FORMULARIO_CAMPOS_CACHE, key = "T(com.zendov.core.multitenancy.TenantContext).getCurrentTenant()")
    public List<FormularioCampoEntity> listarCamposEntidad() {
        requireTenantContext();
        return repository.findAllByOrderByOrdenAsc();
    }

    @Cacheable(value = CacheConfig.FORMULARIO_CAMPOS_CACHE, key = "'dto:' + T(com.zendov.core.multitenancy.TenantContext).getCurrentTenant()")
    public List<FormularioCampoResponseDTO> listarCampos() {
        return listarCamposEntidad().stream()
                .map(FormularioCampoResponseDTO::new)
                .toList();
    }

    public FormularioCampoResponseDTO obtenerCampoPorId(String idStr) {
        requireTenantContext();
        UUID uuid = parseUuidSeguro(idStr);
        Optional<FormularioCampoEntity> opt = Optional.empty();
        if (uuid != null) {
            opt = repository.findById(uuid);
        }
        if (opt.isEmpty()) {
            opt = repository.findByLlave(idStr);
        }
        FormularioCampoEntity entity = opt
                .orElseThrow(() -> new ResourceNotFoundException("Campo no encontrado: " + idStr));
        return new FormularioCampoResponseDTO(entity);
    }

    @Caching(evict = {
            @CacheEvict(value = CacheConfig.FORMULARIO_CAMPOS_CACHE, key = "T(com.zendov.core.multitenancy.TenantContext).getCurrentTenant()"),
            @CacheEvict(value = CacheConfig.FORMULARIO_CAMPOS_CACHE, key = "'dto:' + T(com.zendov.core.multitenancy.TenantContext).getCurrentTenant()"),
            @CacheEvict(value = CacheConfig.FORMULARIO_PUBLICO_CACHE, allEntries = true)
    })
    public List<FormularioCampoResponseDTO> crearDesdePlantilla(String modulo) {
        requireTenantContext();
        String moduloNormalizado = (modulo == null ? "" : modulo).trim().toUpperCase();
        List<PlantillaCampoEntity> plantillas = plantillaRepository.findByModuloOrderByOrdenAsc(moduloNormalizado);
        if (plantillas.isEmpty()) {
            throw new BadRequestException("El módulo '" + modulo + "' no tiene plantillas disponibles.");
        }

        int siguienteOrden = 1;
        FormularioCampoEntity ultimo = repository.findTopByOrderByOrdenDesc();
        if (ultimo != null && ultimo.getOrden() != null) {
            siguienteOrden = ultimo.getOrden() + 1;
        }

        List<FormularioCampoEntity> entitiesParaGuardar = new ArrayList<>();
        for (PlantillaCampoEntity plantilla : plantillas) {
            validarLlave(plantilla.getLlave());
            if (repository.existsByLlave(plantilla.getLlave())) {
                continue;
            }

            FormularioCampoEntity entity = new FormularioCampoEntity();
            entity.setLlave(plantilla.getLlave());
            entity.setEtiqueta(plantilla.getEtiqueta());
            entity.setTipo(plantilla.getTipo());
            entity.setRequerido(Boolean.TRUE.equals(plantilla.getRequerido()));
            entity.setOpciones(plantilla.getOpciones());
            entity.setOrden(siguienteOrden++);
            entity.setReglasValidacion(plantilla.getReglasValidacion());
            entity.setEsEsencial(false);

            entitiesParaGuardar.add(entity);
        }
        List<FormularioCampoEntity> guardados = repository.saveAll(entitiesParaGuardar);
        List<FormularioCampoResponseDTO> creados = guardados.stream()
                .map(FormularioCampoResponseDTO::new)
                .toList();

        log.info("Se crearon {} campos desde la plantilla '{}'.", creados.size(), moduloNormalizado);
        return creados;
    }

    @Caching(evict = {
            @CacheEvict(value = CacheConfig.FORMULARIO_CAMPOS_CACHE, key = "T(com.zendov.core.multitenancy.TenantContext).getCurrentTenant()"),
            @CacheEvict(value = CacheConfig.FORMULARIO_CAMPOS_CACHE, key = "'dto:' + T(com.zendov.core.multitenancy.TenantContext).getCurrentTenant()"),
            @CacheEvict(value = CacheConfig.FORMULARIO_PUBLICO_CACHE, allEntries = true)
    })
    public FormularioCampoResponseDTO crearCampo(FormularioCampoRequestDTO dto) {
        requireTenantContext();
        validarLlave(dto.llave());
        if (repository.existsByLlave(dto.llave())) {
            throw new BadRequestException("Ya existe un campo con la llave: " + dto.llave() + " en este evento.");
        }

        validarOpcionesSegunTipo(dto.tipo(), dto.opciones(), dto.reglasValidacion());
        validarReglasCondicionales(dto.llave(), dto.etiqueta(), dto.orden(), dto.reglasValidacion(), null);

        FormularioCampoEntity entity = new FormularioCampoEntity();
        entity.setLlave(dto.llave());
        entity.setEtiqueta(dto.etiqueta());
        entity.setTipo(dto.tipo());
        entity.setRequerido(dto.requerido());
        entity.setOpciones(dto.opciones());
        entity.setOrden(dto.orden());
        entity.setReglasValidacion(dto.reglasValidacion());
        entity.setEsEsencial(Boolean.TRUE.equals(dto.esEsencial()));

        FormularioCampoEntity guardado = repository.save(entity);
        return new FormularioCampoResponseDTO(guardado);
    }

    @Caching(evict = {
            @CacheEvict(value = CacheConfig.FORMULARIO_CAMPOS_CACHE, key = "T(com.zendov.core.multitenancy.TenantContext).getCurrentTenant()"),
            @CacheEvict(value = CacheConfig.FORMULARIO_CAMPOS_CACHE, key = "'dto:' + T(com.zendov.core.multitenancy.TenantContext).getCurrentTenant()"),
            @CacheEvict(value = CacheConfig.FORMULARIO_PUBLICO_CACHE, allEntries = true)
    })
    public List<FormularioCampoResponseDTO> crearCamposEnLote(List<FormularioCampoRequestDTO> dtos) {
        requireTenantContext();
        if (dtos == null || dtos.isEmpty()) {
            throw new BadRequestException("Debe enviar al menos un campo para crear.");
        }

        Set<String> llavesDelLote = new HashSet<>();
        for (FormularioCampoRequestDTO dto : dtos) {
            validarLlave(dto.llave());
            if (!llavesDelLote.add(dto.llave())) {
                throw new BadRequestException("Llave duplicada dentro del lote: " + dto.llave());
            }
            if (repository.existsByLlave(dto.llave())) {
                throw new BadRequestException("Ya existe un campo con la llave: " + dto.llave() + " en este evento.");
            }
            validarOpcionesSegunTipo(dto.tipo(), dto.opciones(), dto.reglasValidacion());
        }

        int siguienteOrden = 1;
        FormularioCampoEntity ultimo = repository.findTopByOrderByOrdenDesc();
        if (ultimo != null && ultimo.getOrden() != null) {
            siguienteOrden = ultimo.getOrden() + 1;
        }

        Map<String, CampoInfo> contexto = new HashMap<>();
        int tempOrden = siguienteOrden;
        for (FormularioCampoRequestDTO dto : dtos) {
            Integer ord = dto.orden() != null ? dto.orden() : tempOrden++;
            contexto.put(dto.llave(),
                    new CampoInfo(dto.llave(), dto.etiqueta(), ord, extraerGrupo(dto.reglasValidacion())));
        }
        for (FormularioCampoRequestDTO dto : dtos) {
            validarReglasCondicionales(dto.llave(), dto.etiqueta(), contexto.get(dto.llave()).orden(),
                    dto.reglasValidacion(), contexto);
        }

        List<FormularioCampoEntity> paraGuardar = new ArrayList<>();
        for (FormularioCampoRequestDTO dto : dtos) {
            FormularioCampoEntity entity = new FormularioCampoEntity();
            entity.setLlave(dto.llave());
            entity.setEtiqueta(dto.etiqueta());
            entity.setTipo(dto.tipo());
            entity.setRequerido(dto.requerido());
            entity.setOpciones(dto.opciones());
            entity.setOrden(siguienteOrden++);
            entity.setReglasValidacion(dto.reglasValidacion());
            entity.setEsEsencial(Boolean.TRUE.equals(dto.esEsencial()));
            paraGuardar.add(entity);
        }

        List<FormularioCampoEntity> guardados = repository.saveAll(paraGuardar);
        List<FormularioCampoResponseDTO> resultado = guardados.stream()
                .map(FormularioCampoResponseDTO::new)
                .toList();

        log.info("Se crearon {} campos en lote para el evento.", resultado.size());
        return resultado;
    }

    public FormularioCampoResponseDTO actualizarCampo(UUID id, FormularioCampoRequestDTO dto) {
        return actualizarCampo(id != null ? id.toString() : null, dto);
    }

    @Caching(evict = {
            @CacheEvict(value = CacheConfig.FORMULARIO_CAMPOS_CACHE, key = "T(com.zendov.core.multitenancy.TenantContext).getCurrentTenant()"),
            @CacheEvict(value = CacheConfig.FORMULARIO_CAMPOS_CACHE, key = "'dto:' + T(com.zendov.core.multitenancy.TenantContext).getCurrentTenant()"),
            @CacheEvict(value = CacheConfig.FORMULARIO_PUBLICO_CACHE, allEntries = true)
    })
    public FormularioCampoResponseDTO actualizarCampo(String idStr, FormularioCampoRequestDTO dto) {
        requireTenantContext();
        validarLlave(dto.llave());
        validarOpcionesSegunTipo(dto.tipo(), dto.opciones(), dto.reglasValidacion());
        validarReglasCondicionales(dto.llave(), dto.etiqueta(), dto.orden(), dto.reglasValidacion(), null);

        Optional<FormularioCampoEntity> optEntity = Optional.empty();
        UUID uuid = parseUuidSeguro(idStr);
        if (uuid != null) {
            optEntity = repository.findById(uuid);
        }
        if (optEntity.isEmpty() && dto.llave() != null && !dto.llave().isBlank()) {
            optEntity = repository.findByLlave(dto.llave());
        }

        FormularioCampoEntity entity;
        if (optEntity.isPresent()) {
            entity = optEntity.get();
            if (!entity.getLlave().equals(dto.llave()) && repository.existsByLlave(dto.llave())) {
                throw new BadRequestException("Ya existe un campo con la llave: " + dto.llave() + " en este evento.");
            }
        } else {
            if (repository.existsByLlave(dto.llave())) {
                throw new BadRequestException("Ya existe un campo con la llave: " + dto.llave() + " en este evento.");
            }
            entity = new FormularioCampoEntity();
            entity.setEsEsencial(Boolean.TRUE.equals(dto.esEsencial()));
        }

        entity.setLlave(dto.llave());
        entity.setTipo(dto.tipo());
        entity.setEtiqueta(dto.etiqueta());
        entity.setRequerido(dto.requerido());
        entity.setOpciones(dto.opciones());
        if (dto.orden() != null) {
            entity.setOrden(dto.orden());
        } else if (entity.getOrden() == null || entity.getOrden() == 0) {
            FormularioCampoEntity ultimo = repository.findTopByOrderByOrdenDesc();
            entity.setOrden(ultimo != null && ultimo.getOrden() != null ? ultimo.getOrden() + 1 : 1);
        }
        entity.setReglasValidacion(dto.reglasValidacion());
        if (dto.esEsencial() != null) {
            entity.setEsEsencial(dto.esEsencial());
        }

        FormularioCampoEntity actualizado = repository.save(entity);
        return new FormularioCampoResponseDTO(actualizado);
    }

    /**
     * Valida en memoria un lote de campos iniciales sin consultar ni modificar la base de datos.
     */
    public void validarLoteInicialEnMemoria(List<FormularioCampoBulkItemDTO> dtos) {
        if (dtos == null || dtos.isEmpty()) {
            return;
        }

        Set<String> llavesDelLote = new HashSet<>();
        for (FormularioCampoBulkItemDTO dto : dtos) {
            validarLlave(dto.llave());
            if (!llavesDelLote.add(dto.llave())) {
                throw new BadRequestException("Llave duplicada dentro del lote: " + dto.llave());
            }
            validarOpcionesSegunTipo(dto.tipo(), dto.opciones(), dto.reglasValidacion());
        }

        Map<String, CampoInfo> contexto = new HashMap<>();
        int tempOrden = 1;
        for (FormularioCampoBulkItemDTO dto : dtos) {
            Integer ord = dto.orden() != null ? dto.orden() : tempOrden++;
            contexto.put(dto.llave(),
                    new CampoInfo(dto.llave(), dto.etiqueta(), ord, extraerGrupo(dto.reglasValidacion())));
        }
        for (FormularioCampoBulkItemDTO dto : dtos) {
            validarReglasCondicionales(dto.llave(), dto.etiqueta(), contexto.get(dto.llave()).orden(),
                    dto.reglasValidacion(), contexto, false);
        }
    }

    /**
     * Inserta en lote (1 round-trip JDBC) los campos iniciales de un evento recién provisionado,
     * evitando consultas N+1 sobre una tabla recién creada.
     */
    public void insertarCamposInicialesEnEsquema(String tenantId, List<FormularioCampoBulkItemDTO> dtos) {
        if (dtos == null || dtos.isEmpty()) {
            return;
        }
        if (tenantId == null || !VALID_TENANT_ID.matcher(tenantId).matches()) {
            throw new IllegalArgumentException("Identificador de tenant inválido: " + tenantId);
        }
        if (jdbcTemplate == null) {
            throw new IllegalStateException("JdbcTemplate no disponible para inserción batch de campos iniciales");
        }

        String sql = String.format("""
                INSERT INTO "%s".campos_formulario
                    (id, llave, etiqueta, tipo, requerido, opciones, orden, es_esencial, reglas_validacion)
                VALUES (?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?::jsonb)
                """, tenantId);

        int[] ordenHolder = { 1 };
        jdbcTemplate.batchUpdate(sql, dtos, dtos.size(), (ps, dto) -> {
            int orden = dto.orden() != null ? dto.orden() : ordenHolder[0]++;
            if (dto.orden() != null && dto.orden() >= ordenHolder[0]) {
                ordenHolder[0] = dto.orden() + 1;
            }
            ps.setObject(1, UUID.randomUUID());
            ps.setString(2, dto.llave());
            ps.setString(3, dto.etiqueta());
            ps.setString(4, dto.tipo().name());
            ps.setBoolean(5, Boolean.TRUE.equals(dto.requerido()));
            ps.setString(6, toJsonStringOrNull(dto.opciones()));
            ps.setInt(7, orden);
            ps.setBoolean(8, Boolean.TRUE.equals(dto.esEsencial()));
            ps.setString(9, toJsonStringOrNull(dto.reglasValidacion()));
        });
        log.info("{} campos iniciales insertados en lote para el esquema '{}'", dtos.size(), tenantId);
    }

    private String toJsonStringOrNull(JsonNode node) {
        return node != null && !node.isNull() ? node.toString() : null;
    }

    @Caching(evict = {
            @CacheEvict(value = CacheConfig.FORMULARIO_CAMPOS_CACHE, key = "T(com.zendov.core.multitenancy.TenantContext).getCurrentTenant()"),
            @CacheEvict(value = CacheConfig.FORMULARIO_CAMPOS_CACHE, key = "'dto:' + T(com.zendov.core.multitenancy.TenantContext).getCurrentTenant()"),
            @CacheEvict(value = CacheConfig.FORMULARIO_PUBLICO_CACHE, allEntries = true)
    })
    public List<FormularioCampoResponseDTO> actualizarCamposEnLote(List<FormularioCampoBulkItemDTO> dtos) {
        requireTenantContext();
        if (dtos == null || dtos.isEmpty()) {
            throw new BadRequestException("Debe enviar al menos un campo para actualizar.");
        }

        Set<String> llavesDelLote = new HashSet<>();
        for (FormularioCampoBulkItemDTO dto : dtos) {
            validarLlave(dto.llave());
            if (!llavesDelLote.add(dto.llave())) {
                throw new BadRequestException("Llave duplicada dentro del lote: " + dto.llave());
            }
            validarOpcionesSegunTipo(dto.tipo(), dto.opciones(), dto.reglasValidacion());
        }

        int siguienteOrden = 1;
        FormularioCampoEntity ultimo = repository.findTopByOrderByOrdenDesc();
        if (ultimo != null && ultimo.getOrden() != null) {
            siguienteOrden = ultimo.getOrden() + 1;
        }

        Map<String, CampoInfo> contexto = new HashMap<>();
        int tempOrden = siguienteOrden;
        for (FormularioCampoBulkItemDTO dto : dtos) {
            Integer ord = dto.orden() != null ? dto.orden() : tempOrden++;
            contexto.put(dto.llave(),
                    new CampoInfo(dto.llave(), dto.etiqueta(), ord, extraerGrupo(dto.reglasValidacion())));
        }
        for (FormularioCampoBulkItemDTO dto : dtos) {
            validarReglasCondicionales(dto.llave(), dto.etiqueta(), contexto.get(dto.llave()).orden(),
                    dto.reglasValidacion(), contexto);
        }

        List<FormularioCampoEntity> paraGuardar = new ArrayList<>();
        for (FormularioCampoBulkItemDTO dto : dtos) {
            Optional<FormularioCampoEntity> optEntity = Optional.empty();

            UUID uuid = dto.getUuid();
            if (uuid != null) {
                optEntity = repository.findById(uuid);
            }
            if (optEntity.isEmpty()) {
                optEntity = repository.findByLlave(dto.llave());
            }

            FormularioCampoEntity entity;
            if (optEntity.isPresent()) {
                entity = optEntity.get();
            } else {
                entity = new FormularioCampoEntity();
                entity.setEsEsencial(false);
            }

            entity.setLlave(dto.llave());
            entity.setTipo(dto.tipo());
            entity.setEtiqueta(dto.etiqueta());
            entity.setRequerido(Boolean.TRUE.equals(dto.requerido()));
            entity.setOpciones(dto.opciones());
            entity.setOrden(dto.orden() != null ? dto.orden() : siguienteOrden++);
            entity.setReglasValidacion(dto.reglasValidacion());

            paraGuardar.add(entity);
        }

        List<FormularioCampoEntity> guardados = repository.saveAll(paraGuardar);
        List<FormularioCampoResponseDTO> resultado = guardados.stream()
                .map(FormularioCampoResponseDTO::new)
                .toList();

        log.info("Se actualizaron/guardaron {} campos en lote para el evento.", resultado.size());
        return resultado;
    }

    public void reordenarCampos(List<UUID> ids) {
        if (ids == null)
            return;
        reordenarCamposPorString(ids.stream().map(UUID::toString).toList());
    }

    @Caching(evict = {
            @CacheEvict(value = CacheConfig.FORMULARIO_CAMPOS_CACHE, key = "T(com.zendov.core.multitenancy.TenantContext).getCurrentTenant()"),
            @CacheEvict(value = CacheConfig.FORMULARIO_CAMPOS_CACHE, key = "'dto:' + T(com.zendov.core.multitenancy.TenantContext).getCurrentTenant()"),
            @CacheEvict(value = CacheConfig.FORMULARIO_PUBLICO_CACHE, allEntries = true)
    })
    public void reordenarCamposPorString(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        int orden = 1;
        List<FormularioCampoEntity> camposAActualizar = new ArrayList<>();
        for (String idStr : ids) {
            if (idStr == null || idStr.isBlank())
                continue;
            UUID uuid = parseUuidSeguro(idStr);
            Optional<FormularioCampoEntity> opt = Optional.empty();
            if (uuid != null) {
                opt = repository.findById(uuid);
            }
            if (opt.isEmpty()) {
                opt = repository.findByLlave(idStr);
            }
            if (opt.isPresent()) {
                FormularioCampoEntity campo = opt.get();
                campo.setOrden(orden++);
                camposAActualizar.add(campo);
            }
        }
        if (!camposAActualizar.isEmpty()) {
            repository.saveAll(camposAActualizar);
        }
    }

    public void eliminarCampo(UUID id) {
        eliminarCampo(id != null ? id.toString() : null);
    }

    @Caching(evict = {
            @CacheEvict(value = CacheConfig.FORMULARIO_CAMPOS_CACHE, key = "T(com.zendov.core.multitenancy.TenantContext).getCurrentTenant()"),
            @CacheEvict(value = CacheConfig.FORMULARIO_CAMPOS_CACHE, key = "'dto:' + T(com.zendov.core.multitenancy.TenantContext).getCurrentTenant()"),
            @CacheEvict(value = CacheConfig.FORMULARIO_PUBLICO_CACHE, allEntries = true)
    })
    public void eliminarCampo(String idStr) {
        requireTenantContext();
        if (idStr == null || idStr.isBlank()) {
            return;
        }
        UUID uuid = parseUuidSeguro(idStr);
        Optional<FormularioCampoEntity> opt = Optional.empty();
        if (uuid != null) {
            opt = repository.findById(uuid);
        }
        if (opt.isEmpty()) {
            opt = repository.findByLlave(idStr);
        }
        if (opt.isPresent()) {
            FormularioCampoEntity entity = opt.get();
            if (Boolean.TRUE.equals(entity.getEsEsencial())) {
                throw new BadRequestException("No se puede eliminar un campo esencial del formulario.");
            }
            repository.delete(entity);
            log.info("Campo dinámico '{}' eliminado.", entity.getLlave());
        } else {
            log.info("Campo con id/llave '{}' no encontrado en BD para eliminar; operación idempotente completada.",
                    idStr);
        }
    }

    private UUID parseUuidSeguro(String idStr) {
        if (idStr == null || idStr.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(idStr.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static final Set<String> DATASOURCES_VALIDOS = Set.of(
            "COUNTRIES", "PAISES", "TIPOS_DOCUMENTO", "DOCUMENTO", "DOCUMENTOS", "CATALOGO");

    private void validarOpcionesSegunTipo(TipoCampoEnum tipo, JsonNode opciones,
            JsonNode reglasValidacion) {
        if (tipo == TipoCampoEnum.FILE || tipo == TipoCampoEnum.SCALE) {
            throw new BadRequestException("El tipo de campo '" + tipo + "' no está disponible actualmente.");
        }

        validarPatronRegex(reglasValidacion);

        if (reglasValidacion != null && reglasValidacion.has("dataSource")) {
            String dataSource = reglasValidacion.get("dataSource").asText();
            String dsNormalizado = dataSource == null ? "" : dataSource.trim().toUpperCase();
            if (!DATASOURCES_VALIDOS.contains(dsNormalizado)) {
                throw new BadRequestException("El dataSource '" + dataSource + "' no es válido.");
            }
            return;
        }

        if (tipo == TipoCampoEnum.SELECT || tipo == TipoCampoEnum.RADIO) {
            if (opciones == null || opciones.isNull() || opciones.isEmpty()) {
                throw new BadRequestException("Los campos de tipo SELECT o RADIO deben tener al menos una opción.");
            }
            if (opciones.isArray() && opciones.isEmpty()) {
                throw new BadRequestException("Los campos de tipo SELECT o RADIO deben tener al menos una opción.");
            }
        }
    }

    private void validarPatronRegex(JsonNode reglasValidacion) {
        if (reglasValidacion == null || reglasValidacion.isNull()) {
            return;
        }
        String patternStr = null;
        if (reglasValidacion.hasNonNull("pattern")) {
            patternStr = reglasValidacion.get("pattern").asText();
        } else if (reglasValidacion.hasNonNull("regex")) {
            patternStr = reglasValidacion.get("regex").asText();
        }
        if (patternStr != null && !patternStr.isBlank()) {
            if (patternStr.length() > 500) {
                throw new BadRequestException("El patrón regex configurado excede el límite permitido de 500 caracteres.");
            }
            try {
                Pattern.compile(patternStr);
            } catch (PatternSyntaxException e) {
                throw new BadRequestException("El patrón regex configurado es inválido: " + e.getMessage());
            }
        }
    }

    private record CampoInfo(String llave, String etiqueta, Integer orden, String grupo) {
    }

    private String extraerGrupo(JsonNode reglas) {
        if (reglas == null || reglas.isNull())
            return null;
        if (reglas.hasNonNull("grupo"))
            return reglas.get("grupo").asText().trim();
        if (reglas.hasNonNull("group"))
            return reglas.get("group").asText().trim();
        if (reglas.hasNonNull("grupoPregunta"))
            return reglas.get("grupoPregunta").asText().trim();
        if (reglas.hasNonNull("seccion"))
            return reglas.get("seccion").asText().trim();
        if (reglas.hasNonNull("section"))
            return reglas.get("section").asText().trim();
        if (reglas.hasNonNull("categoria"))
            return reglas.get("categoria").asText().trim();
        return null;
    }

    private void validarReglasCondicionales(String llaveActual, String etiquetaActual, Integer ordenActual,
            JsonNode reglasValidacion, Map<String, CampoInfo> contextoCampos) {
        validarReglasCondicionales(llaveActual, etiquetaActual, ordenActual, reglasValidacion, contextoCampos, true);
    }

    private void validarReglasCondicionales(String llaveActual, String etiquetaActual, Integer ordenActual,
            JsonNode reglasValidacion, Map<String, CampoInfo> contextoCampos, boolean buscarPadreEnBd) {
        if (reglasValidacion == null || reglasValidacion.isNull()) {
            return;
        }

        JsonNode condicion = reglasValidacion.get("condicion");
        if (condicion == null || condicion.isNull()) {
            condicion = reglasValidacion.get("condition");
        }
        if (condicion == null || condicion.isNull()) {
            return;
        }

        String campoPadre = null;
        if (condicion.hasNonNull("campoPadreLlave")) {
            campoPadre = condicion.get("campoPadreLlave").asText();
        } else if (condicion.hasNonNull("parentFieldKey")) {
            campoPadre = condicion.get("parentFieldKey").asText();
        }

        if (campoPadre == null || campoPadre.isBlank()) {
            return;
        }

        String campoPadreTrim = campoPadre.trim();

        if (campoPadreTrim.equalsIgnoreCase(llaveActual != null ? llaveActual.trim() : "")) {
            throw new BadRequestException("El campo '" + etiquetaActual + "' no puede depender de sí mismo.");
        }

        CampoInfo padreInfo = null;
        if (contextoCampos != null && contextoCampos.containsKey(campoPadreTrim)) {
            padreInfo = contextoCampos.get(campoPadreTrim);
        } else if (buscarPadreEnBd) {
            Optional<FormularioCampoEntity> opt = repository.findByLlave(campoPadreTrim);
            if (opt.isPresent()) {
                FormularioCampoEntity p = opt.get();
                padreInfo = new CampoInfo(p.getLlave(), p.getEtiqueta(), p.getOrden(),
                        extraerGrupo(p.getReglasValidacion()));
            }
        }

        if (padreInfo == null) {
            throw new BadRequestException(
                    "La pregunta padre '" + campoPadreTrim + "' referenciada por '" + etiquetaActual + "' no existe.");
        }

        if (padreInfo.orden() != null && ordenActual != null && padreInfo.orden() >= ordenActual) {
            throw new BadRequestException("La pregunta padre '" + padreInfo.etiqueta()
                    + "' debe tener un orden menor que la pregunta dependiente '" + etiquetaActual + "'.");
        }

        String grupoHijo = extraerGrupo(reglasValidacion);
        String grupoPadre = padreInfo.grupo();
        if (grupoHijo != null && !grupoHijo.isBlank() && grupoPadre != null && !grupoPadre.isBlank()) {
            if (!grupoHijo.equalsIgnoreCase(grupoPadre)) {
                throw new BadRequestException(
                        "La pregunta dependiente '" + etiquetaActual + "' debe pertenecer al mismo grupo (" + grupoPadre
                                + ") que la pregunta padre ('" + padreInfo.etiqueta() + "').");
            }
        }
    }
}
