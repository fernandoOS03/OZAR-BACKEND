package com.goodNews.genesis.modulos.boletos.listeners;

import com.goodNews.genesis.core.multitenancy.TenantContext;
import com.goodNews.genesis.core.multitenancy.TenantRunner;
import com.goodNews.genesis.modulos.boletos.services.BoletoService;
import com.goodNews.genesis.shared.events.ParticipanteConfirmadoEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import com.goodNews.genesis.core.security.services.EventModuleCapabilityService;
import com.goodNews.genesis.shared.enums.ModuloEnum;

@Slf4j
@Component
@RequiredArgsConstructor
public class BoletoEventListener {

    private final BoletoService boletoService;
    private final TenantRunner tenantRunner;
    private final EventModuleCapabilityService moduleCapabilityService;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleParticipanteConfirmadoEvent(ParticipanteConfirmadoEvent event) {
        if (!moduleCapabilityService.isModuleEnabled(event.getEventoId(), ModuloEnum.BOLETOS)) {
            log.info("Evento sin módulo de boletos habilitado. Se omite envío de boleto para el participante {}",
                    event.getParticipanteId());
            return;
        }
        log.info("Evento recibido: Participante confirmado {}. Iniciando envío de boleto PDF...", event.getParticipanteId());

        String tenantId = event.getTenantId();
        if (tenantId == null || tenantId.equals(TenantContext.DEFAULT_TENANT)) {
            tenantId = TenantContext.getCurrentTenant();
        }

        if (tenantId == null || tenantId.equals(TenantContext.DEFAULT_TENANT)) {
            log.warn("Sin tenant resoluble en el contexto para el participante {}. Boleto no enviado.", event.getParticipanteId());
            return;
        }

        final String targetTenantId = tenantId;
        try {
            tenantRunner.runInTenantContext(targetTenantId, () -> {
                boletoService.enviarBoletoIndividual(event.getParticipanteId());
                log.info("Boleto enviado exitosamente para el participante {}", event.getParticipanteId());
            });
        } catch (Exception e) {
            log.error("Error al enviar el boleto automáticamente para el participante {}: {}", event.getParticipanteId(), e.getMessage(), e);
        }
    }
}
