package com.goodNews.genesis.modulos.correos.listeners;

import java.util.UUID;

import com.goodNews.genesis.core.multitenancy.TenantContext;
import com.goodNews.genesis.shared.enums.TipoDisparadorEnum;
import com.goodNews.genesis.modulos.correos.services.PlantillaCorreoService;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.shared.events.CorreoDisparadorEvent;
import com.goodNews.genesis.shared.events.ParticipanteRegistradoEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Listener de correos desacoplado de la transacción de base de datos.
 *
 * <p>Todos los métodos se ejecutan <strong>después del COMMIT</strong> de la
 * transacción origen ({@code AFTER_COMMIT}), lo que garantiza que:
 * <ul>
 *   <li>El participante ya está persistido en BD antes de enviar el correo.</li>
 *   <li>Un fallo del servidor SMTP no revierte la transacción DB.</li>
 *   <li>La conexión de BD no permanece abierta mientras el SMTP procesa.</li>
 * </ul>
 *
 * <p>Adicionalmente, los métodos son {@code @Async} para no bloquear
 * el hilo HTTP que originó el evento mientras el servidor de correo responde.
 */
import com.goodNews.genesis.core.multitenancy.TenantRunner;

import com.goodNews.genesis.core.security.services.EventModuleCapabilityService;
import com.goodNews.genesis.shared.enums.ModuloEnum;

@Slf4j
@Component
@RequiredArgsConstructor
public class RegistroCorreoEventListener {

    private final ParticipantRepository participantRepository;
    private final EventoRepository eventoRepository;
    private final PlantillaCorreoService plantillaCorreoService;
    private final TenantRunner tenantRunner;
    private final EventModuleCapabilityService moduleCapabilityService;

    // ===========================================================
    // Correo de REGISTRO_INICIAL (post registro de participante)
    // ===========================================================
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleRegistroInicial(ParticipanteRegistradoEvent event) {
        enviarCorreo(
                TipoDisparadorEnum.REGISTRO_INICIAL,
                event.getParticipanteId(),
                event.getEventoId());
    }

    // ===========================================================
    // Correo genérico por disparador (transporte, pago, etc.)
    // ===========================================================

    /**
     * Envía cualquier correo configurado mediante {@link CorreoDisparadorEvent}.
     * Ejemplo: CONFIRMACION_TRANSPORTE, CONFIRMACION_PAGO, etc.
     */
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleCorreoDisparador(CorreoDisparadorEvent event) {
        enviarCorreo(
                event.getTipoDisparador(),
                event.getParticipanteId(),
                event.getEventoId());
    }

    // ===========================================================
    // Helper privado
    // ===========================================================

    private void enviarCorreo(TipoDisparadorEnum tipo, UUID participanteId, UUID eventoId) {
        try {
            if (eventoId == null) {
                log.warn("[Correos] EventoId nulo para participante {}. Correo {} no enviado.", participanteId, tipo);
                return;
            }

            EventoEntity evento = eventoRepository.findById(eventoId).orElse(null);
            if (evento == null) {
                log.warn("[Correos] Evento {} no encontrado. Correo {} no enviado.", eventoId, tipo);
                return;
            }

            // Validar si el módulo de CORREOS está activo en este evento
            if (!moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.CORREOS)) {
                log.info(
                        "[Correos] Módulo CORREOS deshabilitado para evento {}. Correo {} omitido para participante {}.",
                        evento.getNombre(), tipo, participanteId);
                return;
            }

            // Si es confirmación de transporte y el evento no requiere viajes, omitir envío
            if (tipo == TipoDisparadorEnum.CONFIRMACION_TRANSPORTE
                    && !moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.VIAJES)) {
                log.info(
                        "[Correos] Evento {} no requiere viajes. Correo CONFIRMACION_TRANSPORTE omitido para participante {}",
                        evento.getNombre(), participanteId);
                return;
            }

            final EventoEntity finalEvento = evento;
            tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
                ParticipantsEntity participante = participantRepository.findById(participanteId).orElse(null);
                if (participante == null) {
                    log.warn("[Correos] Participante {} no encontrado en tenant {}. Correo {} no enviado.",
                            participanteId, finalEvento.getTenantId(), tipo);
                    return;
                }

                plantillaCorreoService.resolverYEnviar(tipo, participante, finalEvento);
                log.info("[Correos] Correo {} enviado exitosamente a {} (participante {})",
                        tipo, participante.getEmail(), participanteId);
            });

        } catch (Exception e) {
            log.error("[Correos] Error al enviar correo {} para participante {}: {}",
                    tipo, participanteId, e.getMessage(), e);
        }
    }
}
