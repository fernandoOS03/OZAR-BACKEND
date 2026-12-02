package com.zendov.modulos.eventos.services;

import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventConfigurationRepository;
import com.zendov.modulos.pagos.entities.AccountPayEntity;
import com.zendov.modulos.pagos.repositories.AccountPayRepository;
import com.zendov.modulos.pagos.services.TarifaConfigService;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.shared.utils.CredentialCodeGenerator;
import com.zendov.modulos.viajes.entities.TravelInformationEntity;
import com.zendov.shared.enums.EstadoGrupoEnum;
import com.zendov.shared.enums.EstadoHospedajeEnum;
import com.zendov.shared.enums.EstadoPagoEnum;
import com.zendov.shared.enums.EstadoTransporteEnum;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Servicio encargado de la sincronización y recálculo masivo de estados de participantes
 * ante cambios en las capacidades y configuración del evento (M-24).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EventoParticipantesSyncService {

    private static final int BATCH_SIZE = 200;

    private final TenantRunner tenantRunner;
    private final ParticipantRepository participantRepository;
    private final EventConfigurationRepository eventConfigurationRepository;
    private final ParticipantStateContextService participantStateContextService;
    private final AccountPayRepository accountPayRepository;
    private final TarifaConfigService tarifaConfigService;

    public void recalcularEstadosParticipantes(EventoEntity evento,
            boolean pagosAnterior, boolean gruposAnterior,
            boolean hotelesAnterior, boolean viajesAnterior,
            boolean fotochecksAnterior) {
        if (evento == null || evento.getTenantId() == null || evento.getTenantId().isBlank()) {
            return;
        }

        tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
            EventConfiguration config = evento.getConfiguration();
            if (config == null && evento.getId() != null) {
                config = eventConfigurationRepository.findByEventoId(evento.getId()).orElse(null);
            }
            final EventConfiguration finalConfig = config != null ? config
                    : EventConfiguration.defaultForEvento(evento);

            int pageNum = 0;
            int totalRecalculados = 0;
            boolean usingFallback = false;

            while (true) {
                Pageable pageable = PageRequest.of(pageNum, BATCH_SIZE, Sort.by(Sort.Direction.ASC, "createdAt"));
                Page<ParticipantsEntity> page = usingFallback ? null : participantRepository.findAllWithRelations(pageable);
                List<ParticipantsEntity> participantes;
                if (page != null) {
                    participantes = page.getContent();
                } else if (pageNum == 0) {
                    usingFallback = true;
                    participantes = participantRepository.findAllWithRelations();
                } else {
                    break;
                }

                if (participantes == null || participantes.isEmpty()) {
                    if (pageNum == 0) {
                        log.info("Evento '{}': sin participantes, no se recalculan estados", evento.getNombre());
                        return;
                    }
                    break;
                }

                Map<UUID, AccountPayEntity> cuentasPorParticipante = Map.of();
                if (!pagosAnterior && finalConfig.isPagosActivo() && accountPayRepository != null) {
                    List<UUID> participanteIds = participantes.stream()
                            .map(ParticipantsEntity::getId)
                            .filter(Objects::nonNull)
                            .toList();
                    if (!participanteIds.isEmpty()) {
                        try {
                            cuentasPorParticipante = accountPayRepository.findByParticipanteIdIn(participanteIds).stream()
                                    .filter(c -> c.getParticipante() != null && c.getParticipante().getId() != null)
                                    .collect(Collectors.toMap(
                                            c -> c.getParticipante().getId(),
                                            Function.identity(),
                                            (a, b) -> a));
                        } catch (Exception ex) {
                            log.warn("No se pudieron precargar cuentas de pago en lote: {}", ex.getMessage());
                        }
                    }
                }

                List<ParticipantsEntity> modificadosLote = new ArrayList<>();
                for (ParticipantsEntity p : participantes) {
                    boolean modificado = recalcularParticipanteEnLote(
                            p, evento, finalConfig, cuentasPorParticipante,
                            pagosAnterior, gruposAnterior, hotelesAnterior, viajesAnterior, fotochecksAnterior);
                    if (modificado) {
                        participantStateContextService.recalcularEstado(p, evento);
                        modificadosLote.add(p);
                    }
                }
                if (!modificadosLote.isEmpty()) {
                    participantRepository.saveAll(modificadosLote);
                    totalRecalculados += modificadosLote.size();
                }

                if (usingFallback || !page.hasNext()) {
                    break;
                }
                pageNum++;
            }

            if (!pagosAnterior && finalConfig.isPagosActivo() && tarifaConfigService != null) {
                try {
                    tarifaConfigService.sincronizarCuentasPendientes();
                    log.info("Evento '{}': cuentas de cobro sincronizadas tras habilitar módulo de pagos", evento.getNombre());
                } catch (Exception ex) {
                    log.error("Error al sincronizar cuentas de cobro para evento {}: {}", evento.getNombre(), ex.getMessage(), ex);
                }
            }

            log.info("Evento '{}': recalculados estados de {} participante(s)",
                    evento.getNombre(), totalRecalculados);
        });
    }

    private boolean recalcularParticipanteEnLote(
            ParticipantsEntity p,
            EventoEntity evento,
            EventConfiguration finalConfig,
            Map<UUID, AccountPayEntity> cuentasPorParticipante,
            boolean pagosAnterior, boolean gruposAnterior,
            boolean hotelesAnterior, boolean viajesAnterior,
            boolean fotochecksAnterior) {
        boolean modificado = false;

        // 1. PAGOS
        if (pagosAnterior && !finalConfig.isPagosActivo()) {
            p.setEstadoPago(EstadoPagoEnum.NO_APLICA);
            modificado = true;
        } else if (!pagosAnterior && finalConfig.isPagosActivo()) {
            AccountPayEntity cuenta = cuentasPorParticipante != null ? cuentasPorParticipante.get(p.getId()) : null;
            if (cuenta != null && cuenta.getEstado() != null
                    && cuenta.getEstado() != EstadoPagoEnum.NO_APLICA
                    && cuenta.getEstado() != EstadoPagoEnum.PENDIENTE) {
                p.setEstadoPago(cuenta.getEstado());
            } else if (p.getEstadoPago() == EstadoPagoEnum.NO_APLICA) {
                p.setEstadoPago(EstadoPagoEnum.PENDIENTE);
            }
            modificado = true;
        }

        // 2. VIAJES
        if (viajesAnterior && !finalConfig.isViajesActivo()) {
            p.setEstadoTransporte(EstadoTransporteEnum.NO_APLICA);
            modificado = true;
        } else if (!viajesAnterior && finalConfig.isViajesActivo()) {
            if (p.getTravelInformation() != null && tieneDatosTransporteAsignados(p.getTravelInformation())) {
                p.setEstadoTransporte(EstadoTransporteEnum.ASIGNADO);
            } else if (p.getEstadoTransporte() == EstadoTransporteEnum.NO_APLICA) {
                p.setEstadoTransporte(EstadoTransporteEnum.PENDIENTE);
            }
            modificado = true;
        }

        // 3. GRUPOS
        if (gruposAnterior && !finalConfig.isGruposActivo()) {
            p.setEstadoGrupo(EstadoGrupoEnum.NO_APLICA);
            modificado = true;
        } else if (!gruposAnterior && finalConfig.isGruposActivo()) {
            if (p.getGrupo() != null) {
                p.setEstadoGrupo(EstadoGrupoEnum.ASIGNADO);
            } else if (p.getEstadoGrupo() == EstadoGrupoEnum.NO_APLICA) {
                p.setEstadoGrupo(EstadoGrupoEnum.PENDIENTE);
            }
            modificado = true;
        }

        // 4. HOTELES
        if (hotelesAnterior && !finalConfig.isHotelesActivo()) {
            p.setEstadoHospedaje(EstadoHospedajeEnum.NO_APLICA);
            modificado = true;
        } else if (!hotelesAnterior && finalConfig.isHotelesActivo()) {
            if (p.getHabitacion() != null) {
                p.setEstadoHospedaje(EstadoHospedajeEnum.ASIGNADO);
            } else if (p.getEstadoHospedaje() == EstadoHospedajeEnum.NO_APLICA) {
                p.setEstadoHospedaje(EstadoHospedajeEnum.PENDIENTE);
            }
            modificado = true;
        }

        // 5. FOTOCHECKS
        if (!fotochecksAnterior && finalConfig.isFotochecksActivo()) {
            if (p.getCodigoViaje() == null || p.getCodigoViaje().isBlank()) {
                p.setCodigoViaje(CredentialCodeGenerator.generar());
                modificado = true;
            }
        } else if (fotochecksAnterior != finalConfig.isFotochecksActivo()) {
            modificado = true;
        }

        return modificado;
    }

    private boolean tieneDatosTransporteAsignados(TravelInformationEntity ti) {
        if (ti == null) return false;
        return ti.getTipoTransporte() != null
                || (ti.getEmpresaTransporte() != null && !ti.getEmpresaTransporte().isBlank())
                || (ti.getNroVuelo() != null && !ti.getNroVuelo().isBlank());
    }
}
