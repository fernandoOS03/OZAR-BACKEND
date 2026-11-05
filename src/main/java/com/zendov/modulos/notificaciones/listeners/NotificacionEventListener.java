package com.zendov.modulos.notificaciones.listeners;

import java.util.List;
import java.util.UUID;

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

    // ===========================================================
    // 1. Participante Confirmado -> CONFIRMACION_FINAL y ENTREGA_BOLETO opcional
    // ===========================================================
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleParticipanteConfirmado(ParticipanteConfirmadoEvent event) {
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
        try {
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
                    log.info("[Notificaciones] Módulo NOTIFICACIONES/CORREOS deshabilitado. CONFIRMACION_FINAL omitida para participante {}",
                            event.getParticipanteId());
                    return;
                }

                // Despacha confirmación final
                plantillaNotificacionService.resolverYEnviar(TipoDisparadorEnum.CONFIRMACION_FINAL, participante, evento);
                log.info("[Notificaciones] Notificación CONFIRMACION_FINAL enviada para participante {}",
                        event.getParticipanteId());

                // Si hay plantilla activa para ENTREGA_BOLETO y el evento requiere boletos, despacha ENTREGA_BOLETO
                boolean requiereBoletos = (evento != null
                        && moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.BOLETOS))
                        || event.isRequiereBoletos();
                if (requiereBoletos) {
                    List<PlantillaNotificacionEntity> plantillasBoleto = plantillaNotificacionRepository
                            .findByTipoDisparador(TipoDisparadorEnum.ENTREGA_BOLETO);
                    boolean tieneActiva = plantillasBoleto.stream().anyMatch(p -> Boolean.TRUE.equals(p.getActiva()));
                    if (tieneActiva) {
                        plantillaNotificacionService.resolverYEnviar(TipoDisparadorEnum.ENTREGA_BOLETO, participante, evento);
                        log.info("[Notificaciones] Notificación ENTREGA_BOLETO enviada para participante {}",
                                event.getParticipanteId());
                    }
                }
            });
        } catch (Exception e) {
            log.error("[Notificaciones] Error al procesar ParticipanteConfirmadoEvent para participante {}: {}",
                    event.getParticipanteId(), e.getMessage(), e);
        }
    }

    // ===========================================================
    // 2. Registro Inicial (Post-registro de participante con regla de máquina de estados)
    // ===========================================================
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleParticipanteRegistrado(ParticipanteRegistradoEvent event) {
        UUID eventoId = event.getEventoId();
        UUID participanteId = event.getParticipanteId();

        if (eventoId == null) {
            log.warn("[Notificaciones] EventoId nulo para participante {}. Registro omitido.", participanteId);
            return;
        }

        EventoEntity evento = eventoRepository.findById(eventoId).orElse(null);
        if (evento == null) {
            log.warn("[Notificaciones] Evento {} no encontrado. Registro omitido para participante {}.", eventoId, participanteId);
            return;
        }

        if (!isNotificacionesEnabled(evento)) {
            log.info("[Notificaciones] Módulo NOTIFICACIONES/CORREOS deshabilitado para evento {}. Despacho de registro omitido para participante {}.",
                    evento.getNombre(), participanteId);
            return;
        }

        tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
            ParticipantsEntity participante = participantRepository.findById(participanteId).orElse(null);
            if (participante == null) {
                log.warn("[Notificaciones] Participante {} no encontrado en tenant {}.", participanteId, evento.getTenantId());
                return;
            }

            EstadoGeneralEnum estado = participante.getEstadoGeneral();

            // Regla de estados estricta:
            // 1. Si queda en INSCRITO (pagos o viajes pendientes): dispara únicamente REGISTRO_INICIAL (sin boleto)
            // 2. Si nace o pasa directo a CONFIRMADO o COMPLETADO: NO dispares REGISTRO_INICIAL; dispara únicamente CONFIRMACION_FINAL
            if (estado == EstadoGeneralEnum.CONFIRMADO || estado == EstadoGeneralEnum.COMPLETADO) {
                log.info("[Notificaciones] Participante {} registrado con estado {}. Despachando únicamente CONFIRMACION_FINAL (omitido REGISTRO_INICIAL).",
                        participanteId, estado);
                plantillaNotificacionService.resolverYEnviar(TipoDisparadorEnum.CONFIRMACION_FINAL, participante, evento);
            } else {
                log.info("[Notificaciones] Participante {} registrado con estado {}. Despachando REGISTRO_INICIAL.",
                        participanteId, estado);
                plantillaNotificacionService.resolverYEnviar(TipoDisparadorEnum.REGISTRO_INICIAL, participante, evento);
            }
        });
    }

    // ===========================================================
    // 3. Disparador genérico (transporte, pago, etc.)
    // ===========================================================
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleCorreoDisparador(CorreoDisparadorEvent event) {
        UUID eventoId = event.getEventoId();
        UUID participanteId = event.getParticipanteId();
        TipoDisparadorEnum tipo = event.getTipoDisparador();

        if (eventoId == null) {
            log.warn("[Notificaciones] EventoId nulo para participante {}. Notificación {} no enviada.",
                    participanteId, tipo);
            return;
        }

        EventoEntity evento = eventoRepository.findById(eventoId).orElse(null);
        if (evento == null) {
            log.warn("[Notificaciones] Evento {} no encontrado. Notificación {} no enviada.", eventoId, tipo);
            return;
        }

        if (!isNotificacionesEnabled(evento)) {
            log.info("[Notificaciones] Módulo NOTIFICACIONES/CORREOS deshabilitado para evento {}. Notificación {} omitida para participante {}.",
                    evento.getNombre(), tipo, participanteId);
            return;
        }

        if (tipo == TipoDisparadorEnum.CONFIRMACION_TRANSPORTE
                && !moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.VIAJES)) {
            log.info("[Notificaciones] Evento {} no requiere viajes. Notificación CONFIRMACION_TRANSPORTE omitida para participante {}.",
                    evento.getNombre(), participanteId);
            return;
        }

        tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
            ParticipantsEntity participante = participantRepository.findById(participanteId).orElse(null);
            if (participante == null) {
                log.warn("[Notificaciones] Participante {} no encontrado en tenant {}. Notificación {} no enviada.",
                        participanteId, evento.getTenantId(), tipo);
                return;
            }

            plantillaNotificacionService.resolverYEnviar(tipo, participante, evento);
            log.info("[Notificaciones] Notificación {} enviada exitosamente para participante {}", tipo, participanteId);
        });
    }

    private boolean isNotificacionesEnabled(EventoEntity evento) {
        return moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.NOTIFICACIONES)
                || moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.CORREOS);
    }
}
