package com.goodNews.genesis.modulos.correos.listeners;

import com.goodNews.genesis.core.multitenancy.TenantContext;
import com.goodNews.genesis.shared.enums.TipoDisparadorEnum;
import com.goodNews.genesis.modulos.correos.services.PlantillaCorreoService;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.shared.events.ParticipanteConfirmadoEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.goodNews.genesis.core.multitenancy.TenantRunner;

import com.goodNews.genesis.core.security.services.EventModuleCapabilityService;
import com.goodNews.genesis.shared.enums.ModuloEnum;

// Retirado en favor de NotificacionEventListener para evitar duplicación de escuchas.
@Slf4j
@Deprecated
@RequiredArgsConstructor
public class ConfirmacionEventListener {

    private final ParticipantRepository participantRepository;
    private final EventoRepository eventoRepository;
    private final PlantillaCorreoService plantillaCorreoService;
    private final TenantRunner tenantRunner;
    private final EventModuleCapabilityService moduleCapabilityService;

    /**
     * Envía el correo de CONFIRMACION_FINAL cuando un participante transiciona
     * a CONFIRMADO o COMPLETADO.
     * Retirado como listener activo: reemplazado por NotificacionEventListener.
     */
    public void handleParticipanteConfirmado(ParticipanteConfirmadoEvent event) {
        String tenantId = event.getTenantId();
        if (tenantId == null || tenantId.equals(TenantContext.DEFAULT_TENANT)) {
            tenantId = TenantContext.getCurrentTenant();
        }

        if (tenantId == null || tenantId.equals(TenantContext.DEFAULT_TENANT)) {
            log.warn("[Correos] Sin tenant resoluble en el contexto para el participante {}. " +
                    "Correo CONFIRMACION_FINAL no enviado.", event.getParticipanteId());
            return;
        }

        final String targetTenantId = tenantId;
        try {
            tenantRunner.runInTenantContext(targetTenantId, () -> {
                ParticipantsEntity participante = participantRepository.findById(event.getParticipanteId()).orElse(null);
                if (participante == null) {
                    log.warn("[Correos] Participante {} no encontrado. Correo CONFIRMACION_FINAL no enviado.",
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

                if (!moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.CORREOS)) {
                    log.info("[Correos] Módulo CORREOS deshabilitado. Correo CONFIRMACION_FINAL omitido para el participante {}",
                            event.getParticipanteId());
                    return;
                }

                plantillaCorreoService.resolverYEnviar(TipoDisparadorEnum.CONFIRMACION_FINAL, participante, evento);
                log.info("[Correos] Correo CONFIRMACION_FINAL enviado exitosamente para el participante {}",
                        event.getParticipanteId());
            });
        } catch (Exception e) {
            log.error("[Correos] Error al enviar CONFIRMACION_FINAL para el participante {}: {}",
                    event.getParticipanteId(), e.getMessage(), e);
        }
    }
}
