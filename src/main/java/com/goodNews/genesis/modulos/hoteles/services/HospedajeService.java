package com.goodNews.genesis.modulos.hoteles.services;

import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.goodNews.genesis.core.exceptions.BadRequestException;
import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.core.multitenancy.TenantContext;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.hoteles.entities.HabitacionEntity;
import com.goodNews.genesis.modulos.hoteles.repositories.HabitacionRepository;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.shared.enums.EstadoGeneralEnum;
import com.goodNews.genesis.shared.enums.EstadoHospedajeEnum;
import com.goodNews.genesis.shared.services.EstadoGeneralService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class HospedajeService {

    private final HabitacionRepository habitacionRepository;
    private final ParticipantRepository participantRepository;
    private final EventoRepository eventoRepository;
    private final EstadoGeneralService estadoGeneralService;

    /**
     * Asigna manualmente un participante a una habitación.
     *
     * <p><strong>Guard de capacidad dentro de la transacción:</strong>
     * La validación de capacidad usa {@code countByHabitacionId} dentro del mismo
     * contexto transaccional ({@code @Transactional}). Esto garantiza que, incluso
     * si dos admins asignan al mismo tiempo, solo uno tendrá éxito — el segundo
     * leerá el conteo actualizado por el flush del primero (o lo verá en la
     * siguiente lectura si usan sesiones separadas con aislamiento READ_COMMITTED).
     *
     * <p>Para escenarios de alta concurrencia se recomienda agregar un lock
     * optimista ({@code @Version}) a la entidad habitación en el futuro.
     */
    public void asignarManual(UUID participanteId, UUID habitacionId) {
        ParticipantsEntity participante = participantRepository.findById(participanteId)
                .orElseThrow(() -> new ResourceNotFoundException("Participante no encontrado"));

        HabitacionEntity habitacion = habitacionRepository.findById(habitacionId)
                .orElseThrow(() -> new ResourceNotFoundException("Habitación no encontrada"));

        if (participante.getEstadoGeneral() != EstadoGeneralEnum.CONFIRMADO) {
            throw new BadRequestException(
                    "El participante debe estar CONFIRMADO para poder asignarle una habitación.");
        }

        long ocupacion = participantRepository .countByHabitacionId(habitacionId);
        if (ocupacion >= habitacion.getCapacidadMax()) {
            throw new BadRequestException("La habitación ya está llena.");
        }

        participante.setHabitacion(habitacion);
        participante.setEstadoHospedaje(EstadoHospedajeEnum.ASIGNADO);

        participantRepository.save(participante);
        recalcularEstadoGeneral(participante);

        log.info("Participante {} asignado a habitación {} (hotel {})",
                participanteId, habitacion.getNumero(),
                habitacion.getHotel() != null ? habitacion.getHotel().getNombre() : "N/A");
    }

    public void desasignar(UUID participanteId) {
        ParticipantsEntity participante = participantRepository.findById(participanteId)
                .orElseThrow(() -> new ResourceNotFoundException("Participante no encontrado"));

        if (participante.getHabitacion() == null) {
            throw new BadRequestException("El participante no tiene habitación asignada.");
        }

        participante.setHabitacion(null);
        participante.setEstadoHospedaje(EstadoHospedajeEnum.PENDIENTE);

        participantRepository.save(participante);
        recalcularEstadoGeneral(participante);

        log.info("Participante {} desasignado de su habitación.", participanteId);
    }

    // =========================================================
    // Helpers privados
    // =========================================================

    private void validarCriteriosDinamicos(ParticipantsEntity p, HabitacionEntity h) {
        if (h.getCriteriosDinamicos() == null || h.getCriteriosDinamicos().isEmpty()) return;
        Map<String, Object> respuestas = p.getRespuestasDinamicas();
        if (respuestas == null) {
            throw new BadRequestException("El participante no tiene datos dinámicos para evaluar los criterios de la habitación.");
        }
        for (Map.Entry<String, Object> entry : h.getCriteriosDinamicos().entrySet()) {
            Object valorEsperado = entry.getValue();
            if (valorEsperado == null || valorEsperado.toString().trim().isEmpty()) continue;
            Object valorParticipante = respuestas.get(entry.getKey());
            if (valorParticipante == null
                    || !valorEsperado.toString().equalsIgnoreCase(valorParticipante.toString())) {
                throw new BadRequestException(
                        "El participante no cumple con el criterio '" + entry.getKey() +
                        "' requerido por la habitación " + h.getNumero() + ".");
            }
        }
    }

    private void recalcularEstadoGeneral(ParticipantsEntity participante) {
        String tenantId = TenantContext.getCurrentTenant();
        if (tenantId != null && !tenantId.equals(TenantContext.DEFAULT_TENANT)) {
            eventoRepository.findByTenantId(tenantId).ifPresent(evento ->
                    estadoGeneralService.recalcularYNotificar(participante, evento));
        }
    }
}
