package com.zendov.modulos.pagos.services;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.pagos.dtos.TarifaRequestDTO;
import com.zendov.modulos.pagos.dtos.TarifaResponseDTO;
import com.zendov.modulos.pagos.entities.AccountPayEntity;
import com.zendov.modulos.pagos.entities.TarifaConfigEntity;
import com.zendov.modulos.pagos.repositories.AccountPayRepository;
import com.zendov.modulos.pagos.repositories.TarifaConfigRepository;
import com.zendov.modulos.pagos.repositories.TransaccionRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.shared.enums.EstadoPagoEnum;
import com.zendov.shared.enums.MonedasEnum;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import com.zendov.core.config.CacheConfig;
import com.zendov.modulos.formularios.entities.FormularioCampoEntity;
import com.zendov.modulos.formularios.enums.TipoCampoEnum;
import com.zendov.modulos.formularios.repositories.FormularioCampoRepository;
import com.zendov.modulos.pagos.enums.TipoReglaTarifaEnum;
import com.zendov.modulos.pagos.models.CondicionTarifa;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TarifaConfigService {

    private static final int BATCH_SIZE = 200;

    private final TarifaConfigRepository repository;
    private final TarifaEvaluatorService tarifaEvaluatorService;
    private final AccountPayRepository accountPayRepository;
    private final ParticipantRepository participantRepository;
    private final TransaccionRepository transaccionRepository;
    private final FormularioCampoRepository formularioCampoRepository;
    private final EventoRepository eventoRepository;
    private final ParticipantStateContextService participantStateContextService;

    @PersistenceContext
    private EntityManager entityManager;

    @Transactional
    @CacheEvict(value = CacheConfig.TENANT_TARIFAS_CACHE, key = "T(com.zendov.core.multitenancy.TenantContext).getCurrentTenant()")
    public TarifaResponseDTO crearTarifa(TarifaRequestDTO dto) {
        if (dto.fechaInicio() != null && dto.fechaFin() != null && dto.fechaFin().isBefore(dto.fechaInicio())) {
            throw new BadRequestException("La fecha de fin no puede ser anterior a la fecha de inicio");
        }

        validarReglasCondicionales(dto.reglasCondicionales());

        TarifaConfigEntity entity = new TarifaConfigEntity();
        entity.setNombre(dto.nombre());
        entity.setPrecios(dto.precios());
        entity.setFechaInicio(dto.fechaInicio());
        entity.setFechaFin(dto.fechaFin());
        entity.setEsTarifaBase(dto.esTarifaBase());
        entity.setPrioridad(dto.prioridad() != null ? dto.prioridad() : 0);
        entity.setReglasCondicionales(dto.reglasCondicionales());
        entity.setDescripcion(dto.descripcion());
        TarifaConfigEntity saved = repository.save(entity);
        repository.flush();
        sincronizarCuentasPendientes();
        return new TarifaResponseDTO(saved);
    }

    @Transactional(readOnly = true)
    @Cacheable(value = CacheConfig.TENANT_TARIFAS_CACHE, key = "T(com.zendov.core.multitenancy.TenantContext).getCurrentTenant()")
    public List<TarifaResponseDTO> obtenerTarifasTenant() {
        return repository.findAll().stream()
                .map(TarifaResponseDTO::new)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TarifaResponseDTO> listarTodas() {
        return repository.findAll().stream()
                .map(TarifaResponseDTO::new)
                .toList();
    }

    @Transactional
    @CacheEvict(value = CacheConfig.TENANT_TARIFAS_CACHE, key = "T(com.zendov.core.multitenancy.TenantContext).getCurrentTenant()")
    public TarifaResponseDTO actualizarTarifa(java.util.UUID id, TarifaRequestDTO dto) {
        if (dto.fechaInicio() != null && dto.fechaFin() != null && dto.fechaFin().isBefore(dto.fechaInicio())) {
            throw new BadRequestException("La fecha de fin no puede ser anterior a la fecha de inicio");
        }

        validarReglasCondicionales(dto.reglasCondicionales());

        TarifaConfigEntity entity = repository.findById(id)
                .orElseThrow(() -> new com.zendov.core.exceptions.ResourceNotFoundException("Tarifa no encontrada con ID: " + id));

        entity.setNombre(dto.nombre());
        entity.setPrecios(dto.precios());
        entity.setFechaInicio(dto.fechaInicio());
        entity.setFechaFin(dto.fechaFin());
        entity.setEsTarifaBase(dto.esTarifaBase());
        entity.setPrioridad(dto.prioridad() != null ? dto.prioridad() : 0);
        entity.setReglasCondicionales(dto.reglasCondicionales());
        entity.setDescripcion(dto.descripcion());
        TarifaConfigEntity saved = repository.save(entity);
        repository.flush();
        sincronizarCuentasPendientes();
        return new TarifaResponseDTO(saved);
    }

    @Transactional
    @CacheEvict(value = CacheConfig.TENANT_TARIFAS_CACHE, key = "T(com.zendov.core.multitenancy.TenantContext).getCurrentTenant()")
    public void eliminarTarifa(java.util.UUID id) {
        TarifaConfigEntity tarifa = repository.findById(id)
                .orElseThrow(() -> new com.zendov.core.exceptions.ResourceNotFoundException("Tarifa no encontrada con ID: " + id));
        String nombreTarifa = tarifa.getNombre();

        repository.delete(tarifa);
        repository.flush();

        List<TarifaConfigEntity> tarifasRestantes = repository.buscarTarifasVigentes(LocalDate.now());
        TarifaConfigEntity tarifaBaseRestante = repository.findFirstByEsTarifaBaseTrue().orElse(null);

        desbloquearCuentasPorTarifa(nombreTarifa, tarifasRestantes, tarifaBaseRestante);
    }

    private void desbloquearCuentasPorTarifa(String nombreTarifa, List<TarifaConfigEntity> tarifasRestantes, TarifaConfigEntity tarifaBase) {
        UUID lastId = null;
        while (true) {
            List<ParticipantsEntity> batch = participantRepository.findByCategoriaTarifaKeyset(
                    nombreTarifa, lastId, PageRequest.of(0, BATCH_SIZE));
            if (batch == null || batch.isEmpty()) {
                break;
            }

            Map<UUID, AccountPayEntity> cuentasPorParticipante = cargarCuentasSinAbonosPorParticipante(batch);
            List<ParticipantsEntity> participantesParaGuardar = new ArrayList<>();
            List<AccountPayEntity> cuentasParaGuardar = new ArrayList<>();

            for (ParticipantsEntity p : batch) {
                procesarSincronizacionParticipante(p, tarifasRestantes, tarifaBase, participantesParaGuardar, cuentasParaGuardar, cuentasPorParticipante);
            }

            guardarYLimpiarCuentas(participantesParaGuardar, cuentasParaGuardar);

            if (entityManager != null) {
                entityManager.flush();
                entityManager.clear();
            }

            lastId = batch.get(batch.size() - 1).getId();
            if (lastId == null || batch.size() < BATCH_SIZE) {
                break;
            }
        }
    }

    @Transactional
    public void sincronizarCuentasPendientes() {
        List<TarifaConfigEntity> tarifasVigentes = repository.buscarTarifasVigentes(LocalDate.now());
        TarifaConfigEntity tarifaBase = repository.findFirstByEsTarifaBaseTrue().orElse(null);

        UUID lastId = null;
        while (true) {
            List<ParticipantsEntity> batch = participantRepository.findActivePendingSyncKeyset(
                    lastId, PageRequest.of(0, BATCH_SIZE));
            if (batch == null || batch.isEmpty()) {
                break;
            }

            Map<UUID, AccountPayEntity> cuentasPorParticipante = cargarCuentasSinAbonosPorParticipante(batch);
            List<ParticipantsEntity> participantesParaGuardar = new ArrayList<>();
            List<AccountPayEntity> cuentasParaGuardar = new ArrayList<>();

            for (ParticipantsEntity p : batch) {
                procesarSincronizacionParticipante(p, tarifasVigentes, tarifaBase, participantesParaGuardar, cuentasParaGuardar, cuentasPorParticipante);
            }

            guardarYLimpiarCuentas(participantesParaGuardar, cuentasParaGuardar);

            if (entityManager != null) {
                entityManager.flush();
                entityManager.clear();
            }

            lastId = batch.get(batch.size() - 1).getId();
            if (lastId == null || batch.size() < BATCH_SIZE) {
                break;
            }
        }
    }

    private Map<UUID, AccountPayEntity> cargarCuentasSinAbonosPorParticipante(List<ParticipantsEntity> batch) {
        List<UUID> participantIds = batch.stream()
                .map(ParticipantsEntity::getId)
                .filter(Objects::nonNull)
                .toList();
        if (participantIds.isEmpty()) {
            return Map.of();
        }
        return accountPayRepository.findByParticipanteIdInAndTotalAbonadoZero(participantIds)
                .stream()
                .filter(c -> c.getParticipante() != null && c.getParticipante().getId() != null)
                .collect(Collectors.toMap(c -> c.getParticipante().getId(), Function.identity(), (a, b) -> a));
    }

    private void guardarYLimpiarCuentas(
            List<ParticipantsEntity> participantesParaGuardar,
            List<AccountPayEntity> cuentasParaGuardar) {
        if (!cuentasParaGuardar.isEmpty()) {
            accountPayRepository.saveAll(cuentasParaGuardar);
        }
        if (!participantesParaGuardar.isEmpty()) {
            if (participantStateContextService != null && eventoRepository != null) {
                String tenantId = TenantContext.getCurrentTenant();
                if (tenantId != null && !tenantId.isBlank() && !TenantContext.DEFAULT_TENANT.equalsIgnoreCase(tenantId)) {
                    eventoRepository.findByTenantId(tenantId).ifPresent(evento ->
                            participantesParaGuardar.forEach(p -> participantStateContextService.recalcularYNotificar(p, evento))
                    );
                }
            }
            participantRepository.saveAll(participantesParaGuardar);
        }
    }

    private void procesarSincronizacionParticipante(
            ParticipantsEntity p,
            List<TarifaConfigEntity> tarifas,
            TarifaConfigEntity tarifaBase,
            List<ParticipantsEntity> participantesParaGuardar,
            List<AccountPayEntity> cuentasParaGuardar,
            Map<UUID, AccountPayEntity> cuentasPorParticipante) {
        AccountPayEntity cuenta = cuentasPorParticipante != null ? cuentasPorParticipante.get(p.getId()) : null;
        if (cuenta == null && p.getAccountPay() != null) {
            cuenta = p.getAccountPay();
        }
        BigDecimal totalAbonado = (cuenta != null && cuenta.getTotalAbonado() != null)
                ? cuenta.getTotalAbonado()
                : BigDecimal.ZERO;

        if (totalAbonado.compareTo(BigDecimal.ZERO) == 0) {
            TarifaConfigEntity nuevaTarifa = null;
            boolean tieneTarifasPersonalizadas = tarifas != null && tarifas.stream().anyMatch(t -> !t.isEsTarifaBase());

            if (tieneTarifasPersonalizadas && tarifaEvaluatorService != null) {
                nuevaTarifa = tarifaEvaluatorService.evaluarTarifa(p, tarifas);
            } else if (tarifaBase != null) {
                nuevaTarifa = tarifaBase;
            }

            boolean cuentaModificada = false;
            boolean participanteModificado = false;

            if (nuevaTarifa == null) {
                if (cuenta == null) {
                    cuenta = new AccountPayEntity();
                    cuenta.setParticipante(p);
                    cuenta.setTotalAbonado(BigDecimal.ZERO);
                    cuenta.setCodigoMoneda(MonedasEnum.PEN);
                    cuentaModificada = true;
                }
                if (p.getCategoriaTarifa() != null) {
                    p.setCategoriaTarifa(null);
                    participanteModificado = true;
                }
                if (p.getEstadoPago() != EstadoPagoEnum.PENDIENTE) {
                    p.setEstadoPago(EstadoPagoEnum.PENDIENTE);
                    participanteModificado = true;
                }
                if (cuenta.getTarifaEstimada() != null) {
                    cuenta.setTarifaEstimada(null);
                    cuentaModificada = true;
                }
                if (cuenta.getTarifaCongelada() != null) {
                    cuenta.setTarifaCongelada(null);
                    cuentaModificada = true;
                }
                if (cuenta.getEstado() != EstadoPagoEnum.PENDIENTE) {
                    cuenta.setEstado(EstadoPagoEnum.PENDIENTE);
                    cuentaModificada = true;
                }
                if (p.getAccountPay() != cuenta) {
                    p.setAccountPay(cuenta);
                    participanteModificado = true;
                }
            } else {
                String nuevoNombreTarifa = nuevaTarifa.getNombre();
                if (!Objects.equals(p.getCategoriaTarifa(), nuevoNombreTarifa)) {
                    p.setCategoriaTarifa(nuevoNombreTarifa);
                    participanteModificado = true;
                }

                if (cuenta == null) {
                    cuenta = new AccountPayEntity();
                    cuenta.setParticipante(p);
                    cuenta.setTotalAbonado(BigDecimal.ZERO);
                    cuentaModificada = true;
                }

                MonedasEnum moneda = cuenta.getCodigoMoneda() != null ? cuenta.getCodigoMoneda() : MonedasEnum.PEN;
                BigDecimal nuevoPrecio = BigDecimal.ZERO;

                if (nuevaTarifa.getPrecios() != null && !nuevaTarifa.getPrecios().isEmpty()) {
                    if (cuenta.getCodigoMoneda() != null && nuevaTarifa.getPrecios().containsKey(cuenta.getCodigoMoneda())) {
                        nuevoPrecio = nuevaTarifa.getPrecios().get(cuenta.getCodigoMoneda());
                    } else if (nuevaTarifa.getPrecios().containsKey(MonedasEnum.PEN)) {
                        moneda = MonedasEnum.PEN;
                        nuevoPrecio = nuevaTarifa.getPrecios().get(MonedasEnum.PEN);
                    } else {
                        Map.Entry<MonedasEnum, BigDecimal> first = nuevaTarifa.getPrecios().entrySet().iterator().next();
                        moneda = first.getKey();
                        nuevoPrecio = first.getValue();
                    }
                }
                if (nuevoPrecio == null) {
                    nuevoPrecio = BigDecimal.ZERO;
                }

                if (cuenta.getCodigoMoneda() != moneda) {
                    cuenta.setCodigoMoneda(moneda);
                    cuentaModificada = true;
                }

                if (nuevoPrecio.compareTo(BigDecimal.ZERO) == 0) {
                    if (p.getEstadoPago() != EstadoPagoEnum.EXONERADO) {
                        p.setEstadoPago(EstadoPagoEnum.EXONERADO);
                        participanteModificado = true;
                    }
                    if (cuenta.getTarifaEstimada() == null || cuenta.getTarifaEstimada().compareTo(BigDecimal.ZERO) != 0) {
                        cuenta.setTarifaEstimada(BigDecimal.ZERO);
                        cuentaModificada = true;
                    }
                    if (cuenta.getTarifaCongelada() == null || cuenta.getTarifaCongelada().compareTo(BigDecimal.ZERO) != 0) {
                        cuenta.setTarifaCongelada(BigDecimal.ZERO);
                        cuentaModificada = true;
                    }
                    if (cuenta.getEstado() != EstadoPagoEnum.EXONERADO) {
                        cuenta.setEstado(EstadoPagoEnum.EXONERADO);
                        cuentaModificada = true;
                    }
                } else {
                    if (p.getEstadoPago() != EstadoPagoEnum.PENDIENTE) {
                        p.setEstadoPago(EstadoPagoEnum.PENDIENTE);
                        participanteModificado = true;
                    }
                    if (cuenta.getTarifaEstimada() == null || cuenta.getTarifaEstimada().compareTo(nuevoPrecio) != 0) {
                        cuenta.setTarifaEstimada(nuevoPrecio);
                        cuentaModificada = true;
                    }
                    if (cuenta.getTarifaCongelada() != null) {
                        cuenta.setTarifaCongelada(null);
                        cuentaModificada = true;
                    }
                    if (cuenta.getEstado() != EstadoPagoEnum.PENDIENTE) {
                        cuenta.setEstado(EstadoPagoEnum.PENDIENTE);
                        cuentaModificada = true;
                    }
                }

                if (p.getAccountPay() != cuenta) {
                    p.setAccountPay(cuenta);
                    participanteModificado = true;
                }
            }

            if (cuentaModificada || cuenta.getId() == null) {
                cuentasParaGuardar.add(cuenta);
            }
            if (participanteModificado) {
                participantesParaGuardar.add(p);
            }
        }
    }

    private void validarReglasCondicionales(List<CondicionTarifa> reglas) {
        if (reglas == null || reglas.isEmpty()) {
            return;
        }

        List<FormularioCampoEntity> camposFormulario = formularioCampoRepository.findAllByOrderByOrdenAsc();
        Map<String, FormularioCampoEntity> camposPorLlave = camposFormulario.stream()
                .collect(Collectors.toMap(c -> c.getLlave().toLowerCase(), Function.identity(), (a, b) -> a));

        for (CondicionTarifa regla : reglas) {
            if (regla.getTipoRegla() == null) {
                regla.setTipoRegla(TipoReglaTarifaEnum.CAMPO_FORMULARIO);
            }

            if (regla.getCampo() == null || regla.getCampo().isBlank()) {
                throw new BadRequestException("Cada regla condicional debe especificar el campo del formulario sobre el que evalúa.");
            }

            String llaveLower = regla.getCampo().toLowerCase();
            FormularioCampoEntity campo = camposPorLlave.get(llaveLower);

            if (regla.getTipoRegla() == TipoReglaTarifaEnum.EDAD_CALCULADA) {
                if (campo == null) {
                    throw new BadRequestException("Para configurar una regla por edad, el formulario del evento debe incluir el campo de fecha de nacimiento ('" + regla.getCampo() + "'). Agrega este campo en el formulario de inscripción antes de guardar la tarifa.");
                }
                if (campo.getTipo() != TipoCampoEnum.DATE && campo.getTipo() != TipoCampoEnum.DATETIME) {
                    throw new BadRequestException("El campo '" + campo.getEtiqueta() + "' debe ser de tipo DATE para calcular la edad.");
                }
                if (regla.getValor() == null || regla.getValor().isBlank()) {
                    throw new BadRequestException("Debes indicar un valor numérico para la edad en la regla condicional.");
                }
                try {
                    Double.parseDouble(regla.getValor());
                } catch (NumberFormatException e) {
                    throw new BadRequestException("El valor de edad '" + regla.getValor() + "' no es un número válido.");
                }
            } else {
                if (!camposFormulario.isEmpty() && campo == null) {
                    throw new BadRequestException("El campo '" + regla.getCampo() + "' especificado en la condición no existe en el formulario del evento.");
                }
            }
        }
    }
}
