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

@Slf4j
@Component
@RequiredArgsConstructor
public class ConfirmacionEventListener {

    private final ParticipantRepository participantRepository;
    private final EventoRepository eventoRepository;
    private final PlantillaCorreoService plantillaCorreoService;

    /**
     * Envía el correo de CONFIRMACION_FINAL cuando un participante transiciona
     * a CONFIRMADO o COMPLETADO.
     *
     * <p>Se ejecuta tras el commit (AFTER_COMMIT) en el mismo hilo, por lo que
     * el {@link TenantContext} del request sigue disponible para resolver el
     * schema del evento y sus plantillas.</p>
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleParticipanteConfirmado(ParticipanteConfirmadoEvent event) {
        String tenantId = TenantContext.getCurrentTenant();
        if (tenantId == null || tenantId.equals(TenantContext.DEFAULT_TENANT)) {
            log.warn("[Correos] Sin tenant resoluble en el contexto para el participante {}. " +
                    "Correo CONFIRMACION_FINAL no enviado.", event.getParticipanteId());
            return;
        }

        try {
            ParticipantsEntity participante = participantRepository.findById(event.getParticipanteId()).orElse(null);
            if (participante == null) {
                log.warn("[Correos] Participante {} no encontrado. Correo CONFIRMACION_FINAL no enviado.",
                        event.getParticipanteId());
                return;
            }

            EventoEntity evento = eventoRepository.findByTenantId(tenantId).orElse(null);
            plantillaCorreoService.resolverYEnviar(TipoDisparadorEnum.CONFIRMACION_FINAL, participante, evento);
        } catch (Exception e) {
            log.error("[Correos] Error al enviar CONFIRMACION_FINAL para el participante {}: {}",
                    event.getParticipanteId(), e.getMessage(), e);
        }
    }
}
