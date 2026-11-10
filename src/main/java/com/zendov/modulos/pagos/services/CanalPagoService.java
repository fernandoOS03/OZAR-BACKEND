package com.zendov.modulos.pagos.services;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.modulos.pagos.dtos.CanalPagoDTO;
import com.zendov.modulos.pagos.dtos.CanalPagoRequestDTO;
import com.zendov.modulos.pagos.entities.CanalPagoEntity;
import com.zendov.modulos.pagos.enums.TipoMetodoPago;
import com.zendov.modulos.pagos.repositories.CanalPagoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CanalPagoService {

    private final CanalPagoRepository repository;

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
}
