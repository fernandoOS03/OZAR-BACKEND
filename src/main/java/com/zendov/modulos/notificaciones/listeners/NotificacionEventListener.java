package com.zendov.modulos.notificaciones.listeners;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.core.security.services.EventModuleCapabilityService;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.notificaciones.entities.PlantillaNotificacionEntity;
import com.zendov.modulos.notificaciones.repositories.PlantillaNotificacionRepository;
import com.zendov.modulos.notificaciones.services.PlantillaNotificacionService;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.ModuloEnum;
import com.zendov.shared.enums.TipoDisparadorEnum;
import com.zendov.shared.events.CorreoDisparadorEvent;
import com.zendov.shared.events.ParticipanteConfirmadoEvent;
import com.zendov.shared.events.ParticipanteRegistradoEvent;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * M-03: Listener asincrono acotado a "notificacionesExecutor" con manejo integral de excepciones
 * y ejecucion desacoplada de transacciones largas de base de datos.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificacionEventListener {

    private final ParticipantRepository participantRepository;
    private final EventoRepository eventoRepository;
    private final PlantillaNotificacionService plantillaNotificacionService;
    private final PlantillaNotificacionRepository plantillaNotificacionRepository;
    private final TenantRunner tenantRunner;
    private final EventModuleCapabilityService moduleCapabilityService;

    private record ConfirmadoData(ParticipantsEntity participante, EventoEntity evento, boolean enviarBoleto) {}

    // ===========================================================
    // 1. Participante Confirmado -> CONFIRMACION_FINAL y ENTREGA_BOLETO opcional
    // ===========================================================
    @Async("notificacionesExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleParticipanteConfirmado(ParticipanteConfirmadoEvent event) {
        try {
            String tenantId = event.getTenantId();
            if (tenantId == null || tenantId.equals(TenantContext.DEFAULT_TENANT)) {
                if (event.getEventoId() != null) {
                    tenantId = eventoRepository.findById(event.getEventoId())
                            .map(EventoEntity::getTenantId)
                            .orElse(null);
                }
            }
            if (tenantId == null || tenantId.equals(TenantContext.DEFAULT_TENANT)) {
                tenantId = TenantContext.getCurrentTenant();
            }

            if (tenantId == null || tenantId.equals(TenantContext.DEFAULT_TENANT)) {
                log.warn("[Notificaciones] Sin tenant resoluble en el contexto para participante {}. CONFIRMACION_FINAL no enviada.",
                        event.getParticipanteId());
                return;
            }

            final String targetTenantId = tenantId;
            final AtomicReference<ConfirmadoData> dataRef = new AtomicReference<>();

            // 1. Lectura en transaccion corta de tenant
            tenantRunner.runInTenantContext(targetTenantId, () -> {
                ParticipantsEntity participante = participantRepository.findById(event.getParticipanteId())
                        .orElse(null);
                if (participante == null) {
                    log.warn("[Notificaciones] Participante {} no encontrado. CONFIRMACION_FINAL no enviada.",
                            event.getParticipanteId());
                    return;
                }

                EventoEntity evento = null;
                if (event.getEventoId() != null) {
                    evento = eventoRepository.findById(event.getEventoId()).orElse(null);
                }
                if (evento == null) {
                    evento = eventoRepository.findByTenantId(targetTenantId).orElse(null);
                }

                if (!isNotificacionesEnabled(evento)) {
                    log.info("[Notificaciones] Modulo NOTIFICACIONES/CORREOS deshabilitado. CONFIRMACION_FINAL omitida para participante {}",
                            event.getParticipanteId());
                    return;
                }

                boolean requiereBoletos = evento != null
                        ? moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.BOLETOS)
                        : event.isRequiereBoletos();

                boolean tieneActiva = false;
                if (requiereBoletos) {
                    List<PlantillaNotificacionEntity> plantillasBoleto = plantillaNotificacionRepository
                            .findByTipoDisparador(TipoDisparadorEnum.ENTREGA_BOLETO);
                    tieneActiva = plantillasBoleto.stream().anyMatch(p -> Boolean.TRUE.equals(p.getActiva()));
                }

                dataRef.set(new ConfirmadoData(participante, evento, tieneActiva));
            });

            ConfirmadoData data = dataRef.get();
            if (data == null) {
                return;
            }

            // 2. Envio FUERA de TenantRunner para no retener conexion de BD durante I/O externo
            String prevTenant = TenantContext.getCurrentTenant();
            TenantContext.setCurrentTenant(targetTenantId);
            try {
                plantillaNotificacionService.resolverYEnviar(TipoDisparadorEnum.CONFIRMACION_FINAL, data.participante(), data.evento());
                log.info("[Notificaciones] Notificacion CONFIRMACION_FINAL enviada para participante {}",
                        event.getParticipanteId());

                if (data.enviarBoleto()) {
                    plantillaNotificacionService.resolverYEnviar(TipoDisparadorEnum.ENTREGA_BOLETO, data.participante(), data.evento());
                    log.info("[Notificaciones] Notificacion ENTREGA_BOLETO enviada para participante {}",
                            event.getParticipanteId());
                }
            } finally {
                if (prevTenant != null) {
                    TenantContext.setCurrentTenant(prevTenant);
                } else {
                    TenantContext.clear();
                }
            }
        } catch (Exception e) {
            log.error("[Notificaciones] Error al procesar ParticipanteConfirmadoEvent para participante {}: {}",
                    event.getParticipanteId(), e.getMessage(), e);
        }
    }

    // ===========================================================
    // 2. Registro Inicial (Post-registro de participante con regla de maquina de estados)
    // ===========================================================
    @Async("notificacionesExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleParticipanteRegistrado(ParticipanteRegistradoEvent event) {
        try {
            UUID eventoId = event.getEventoId();
            UUID participanteId = event.getParticipanteId();

            if (eventoId == null || participanteId == null) {
                log.warn("[Notificaciones] EventoId o ParticipanteId nulo. Registro omitido.");
                return;
            }

            EventoEntity evento = eventoRepository.findById(eventoId).orElse(null);
            if (evento == null) {
                log.warn("[Notificaciones] Evento {} no encontrado. Registro omitido para participante {}.", eventoId, participanteId);
                return;
            }

            if (!isNotificacionesEnabled(evento)) {
                log.info("[Notificaciones] Modulo NOTIFICACIONES/CORREOS deshabilitado para evento {}. Despacho de registro omitido para participante {}.",
                        evento.getNombre(), participanteId);
                return;
            }

            final AtomicReference<ParticipantsEntity> partRef = new AtomicReference<>();
            tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
                partRef.set(participantRepository.findById(participanteId).orElse(null));
            });

            ParticipantsEntity participante = partRef.get();
            if (participante == null) {
                log.warn("[Notificaciones] Participante {} no encontrado en tenant {}.", participanteId, evento.getTenantId());
                return;
            }

            EstadoGeneralEnum estado = participante.getEstadoGeneral();
            String prevTenant = TenantContext.getCurrentTenant();
            TenantContext.setCurrentTenant(evento.getTenantId());
            try {
                if (estado == EstadoGeneralEnum.CONFIRMADO || estado == EstadoGeneralEnum.COMPLETADO) {
                    log.info("[Notificaciones] Participante {} registrado con estado {}. Despachando unicamente CONFIRMACION_FINAL (omitido REGISTRO_INICIAL).",
                            participanteId, estado);
                    plantillaNotificacionService.resolverYEnviar(TipoDisparadorEnum.CONFIRMACION_FINAL, participante, evento);
                } else {
                    log.info("[Notificaciones] Participante {} registrado con estado {}. Despachando REGISTRO_INICIAL.",
                            participanteId, estado);
                    plantillaNotificacionService.resolverYEnviar(TipoDisparadorEnum.REGISTRO_INICIAL, participante, evento);
                }
            } finally {
                if (prevTenant != null) {
                    TenantContext.setCurrentTenant(prevTenant);
                } else {
                    TenantContext.clear();
                }
            }
        } catch (Exception e) {
            log.error("[Notificaciones] Error al procesar ParticipanteRegistradoEvent para participante {}: {}",
                    event.getParticipanteId(), e.getMessage(), e);
        }
    }

    // ===========================================================
    // 3. Disparador generico (transporte, pago, etc.)
    // ===========================================================
    @Async("notificacionesExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleCorreoDisparador(CorreoDisparadorEvent event) {
        try {
            UUID eventoId = event.getEventoId();
            UUID participanteId = event.getParticipanteId();
            TipoDisparadorEnum tipo = event.getTipoDisparador();

            if (eventoId == null || participanteId == null || tipo == null) {
                log.warn("[Notificaciones] Datos insuficientes para CorreoDisparadorEvent: eventoId={}, participanteId={}, tipo={}",
                        eventoId, participanteId, tipo);
                return;
            }

            EventoEntity evento = eventoRepository.findById(eventoId).orElse(null);
            if (evento == null) {
                log.warn("[Notificaciones] Evento {} no encontrado. Notificacion {} no enviada.", eventoId, tipo);
                return;
            }

            if (!isNotificacionesEnabled(evento)) {
                log.info("[Notificaciones] Modulo NOTIFICACIONES/CORREOS deshabilitado para evento {}. Notificacion {} omitida para participante {}.",
                        evento.getNombre(), tipo, participanteId);
                return;
            }

            if (tipo == TipoDisparadorEnum.CONFIRMACION_TRANSPORTE
                    && !moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.VIAJES)) {
                log.info("[Notificaciones] Evento {} no requiere viajes. Notificacion CONFIRMACION_TRANSPORTE omitida para participante {}.",
                        evento.getNombre(), participanteId);
                return;
            }

            final AtomicReference<ParticipantsEntity> partRef = new AtomicReference<>();
            tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
                partRef.set(participantRepository.findById(participanteId).orElse(null));
            });

            ParticipantsEntity participante = partRef.get();
            if (participante == null) {
                log.warn("[Notificaciones] Participante {} no encontrado en tenant {}. Notificacion {} no enviada.",
                        participanteId, evento.getTenantId(), tipo);
                return;
            }

            String prevTenant = TenantContext.getCurrentTenant();
            TenantContext.setCurrentTenant(evento.getTenantId());
            try {
                plantillaNotificacionService.resolverYEnviar(tipo, participante, evento);
                log.info("[Notificaciones] Notificacion {} enviada exitosamente para participante {}", tipo, participanteId);
            } finally {
                if (prevTenant != null) {
                    TenantContext.setCurrentTenant(prevTenant);
                } else {
                    TenantContext.clear();
                }
            }
        } catch (Exception e) {
            log.error("[Notificaciones] Error al procesar CorreoDisparadorEvent para participante {}: {}",
                    event.getParticipanteId(), e.getMessage(), e);
        }
    }

    private boolean isNotificacionesEnabled(EventoEntity evento) {
        return moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.NOTIFICACIONES)
                || moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.CORREOS);
    }
}