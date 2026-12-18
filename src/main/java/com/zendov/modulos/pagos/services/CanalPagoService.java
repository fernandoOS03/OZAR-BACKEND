package com.zendov.modulos.pagos.services;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.modulos.pagos.dtos.CanalPagoDTO;
import com.zendov.modulos.pagos.dtos.CanalPagoRequestDTO;
import com.zendov.modulos.pagos.entities.CanalPagoEntity;
import com.zendov.modulos.pagos.enums.TipoMetodoPago;
import com.zendov.modulos.pagos.repositories.CanalPagoRepository;
import com.zendov.shared.services.CatalogoService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class CanalPagoService {

    private static final Pattern VALID_TENANT_ID = Pattern.compile("^evt_[a-z0-9_]{1,59}$");

    private final CanalPagoRepository repository;
    private final CatalogoService catalogoService;
    private final JdbcTemplate jdbcTemplate;

    public CanalPagoService(CanalPagoRepository repository) {
        this(repository, null, null);
    }

    @Autowired
    public CanalPagoService(
            CanalPagoRepository repository,
            CatalogoService catalogoService,
            JdbcTemplate jdbcTemplate) {
        this.repository = repository;
        this.catalogoService = catalogoService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public List<CanalPagoDTO> listarTodos() {
        return repository.findAllActivos().stream().map(this::toDTO).toList();
    }

    @Transactional(readOnly = true)
    public List<CanalPagoDTO> listarHabilitados() {
        return repository.findHabilitados().stream().map(this::toDTO).toList();
    }

    @Transactional(readOnly = true)
    public List<CanalPagoDTO> listarPorTipo(TipoMetodoPago tipo) {
        return repository.findByTipo(tipo).stream().map(this::toDTO).toList();
    }

    @Transactional
    public CanalPagoDTO crear(CanalPagoRequestDTO dto) {
        if (repository.existsByTipoAndNombreIgnoreCaseAndDeletedAtIsNull(dto.tipo(), dto.nombre())) {
            throw new BadRequestException(
                    "Ya existe un canal '" + dto.nombre() + "' para el tipo " + dto.tipo().name());
        }
        CanalPagoEntity entity = CanalPagoEntity.builder()
                .tipo(dto.tipo())
                .nombre(dto.nombre())
                .activo(dto.activo())
                .esDefault(false)
                .build();
        return toDTO(repository.save(entity));
    }

    @Transactional
    public CanalPagoDTO actualizar(UUID id, CanalPagoRequestDTO dto) {
        CanalPagoEntity entity = resolverCanal(id);
        if (repository.existsByTipoAndNombreIgnoreCaseAndIdNotAndDeletedAtIsNull(dto.tipo(), dto.nombre(), id)) {
            throw new BadRequestException(
                    "Ya existe un canal '" + dto.nombre() + "' para el tipo " + dto.tipo().name());
        }
        entity.setTipo(dto.tipo());
        entity.setNombre(dto.nombre());
        entity.setActivo(dto.activo());
        return toDTO(repository.save(entity));
    }

    @Transactional
    public void deshabilitar(UUID id) {
        CanalPagoEntity entity = resolverCanal(id);
        entity.setActivo(false);
        repository.save(entity);
    }

    @Transactional
    public void eliminar(UUID id) {
        CanalPagoEntity entity = resolverCanal(id);
        if (entity.isEsDefault()) {
            throw new BadRequestException("No se puede eliminar un canal marcado como predeterminado del sistema");
        }
        entity.setDeletedAt(LocalDateTime.now());
        entity.setActivo(false);
        repository.save(entity);
    }

    public CanalPagoEntity resolverCanalActivo(UUID id) {
        CanalPagoEntity canal = repository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Canal de pago no encontrado: " + id));
        if (!canal.isActivo()) {
            throw new BadRequestException("El canal de pago '" + canal.getNombre() + "' está deshabilitado");
        }
        return canal;
    }

    private CanalPagoEntity resolverCanal(UUID id) {
        return repository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Canal de pago no encontrado: " + id));
    }

    private CanalPagoDTO toDTO(CanalPagoEntity e) {
        return new CanalPagoDTO(
                e.getId(), e.getTipo(), e.getNombre(), e.isActivo(), e.isEsDefault(), e.getUpdatedAt());
    }

    private record CanalSeed(UUID id, TipoMetodoPago tipo, String nombre, boolean esDefault) {
    }

    /**
     * Siembra en lote los canales de pago estándar usando {@link CatalogoService} como única fuente
     * de verdad cuando el módulo de pagos se activa para un evento.
     */
    public void sembrarCanalesInicialesEnEsquema(String tenantId) {
        if (tenantId == null || !VALID_TENANT_ID.matcher(tenantId).matches()) {
            throw new IllegalArgumentException("Identificador de tenant inválido: " + tenantId);
        }
        if (catalogoService == null || jdbcTemplate == null) {
            return;
        }

        List<CanalSeed> seeds = new ArrayList<>();
        seeds.add(new CanalSeed(UUID.randomUUID(), TipoMetodoPago.EFECTIVO, "Efectivo", true));

        CatalogoService.EntidadesFinancieras ef = catalogoService.obtenerEntidadesFinancieras();
        if (ef != null) {
            agregarSeeds(seeds, ef.billeteras(), TipoMetodoPago.BILLETERA_DIGITAL);
            agregarSeeds(seeds, ef.bancos(), TipoMetodoPago.TRANSFERENCIA_BANCARIA);
            agregarSeeds(seeds, ef.cajas(), TipoMetodoPago.TRANSFERENCIA_BANCARIA);
        }

        String sql = String.format("""
                INSERT INTO "%s".canal_pago (id, tipo, nombre, activo, es_default, created_at, updated_at)
                VALUES (?, ?, ?, true, ?, NOW(), NOW())
                ON CONFLICT (tipo, nombre) DO NOTHING
                """, tenantId);

        jdbcTemplate.batchUpdate(sql, seeds, seeds.size(), (ps, seed) -> {
            ps.setObject(1, seed.id());
            ps.setString(2, seed.tipo().name());
            ps.setString(3, seed.nombre());
            ps.setBoolean(4, seed.esDefault());
        });
    }

    private void agregarSeeds(List<CanalSeed> target, List<String> nombres, TipoMetodoPago tipo) {
        if (nombres == null) {
            return;
        }
        for (String nombre : nombres) {
            if (nombre != null && !nombre.isBlank()) {
                target.add(new CanalSeed(UUID.randomUUID(), tipo, nombre.trim(), false));
            }
        }
    }
}
