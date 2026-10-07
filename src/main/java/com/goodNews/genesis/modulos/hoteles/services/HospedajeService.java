package com.goodNews.genesis.modulos.hoteles.services;

import java.time.LocalDate;
import java.time.Period;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.goodNews.genesis.core.exceptions.BadRequestException;
import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.core.exceptions.UnprocessableEntityException;
import com.goodNews.genesis.core.multitenancy.TenantContext;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.hoteles.entities.HabitacionEntity;
import com.goodNews.genesis.modulos.hoteles.repositories.HabitacionRepository;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.shared.enums.EstadoGeneralEnum;
import com.goodNews.genesis.shared.enums.EstadoHospedajeEnum;
import com.goodNews.genesis.shared.services.EstadoGeneralService;
import com.goodNews.genesis.shared.utils.CriteriosDinamicosEvaluator;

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

    public void asignarManual(UUID participanteId, UUID habitacionId) {
        ParticipantsEntity participante = participantRepository.findById(participanteId)
                .orElseThrow(() -> new ResourceNotFoundException("Participante no encontrado"));

        HabitacionEntity habitacion = habitacionRepository.findById(habitacionId)
                .orElseThrow(() -> new ResourceNotFoundException("Habitación no encontrada"));

        if (participante.getEstadoGeneral() != EstadoGeneralEnum.CONFIRMADO &&
            participante.getEstadoGeneral() != EstadoGeneralEnum.COMPLETADO) {
            throw new BadRequestException(
                    "El participante debe estar CONFIRMADO para poder asignarle una habitación.");
        }

        // 1. Capacidad máxima de la habitación
        long ocupacion = participantRepository.countByHabitacionId(habitacionId);
        if (ocupacion >= habitacion.getCapacidadMax()) {
            throw new UnprocessableEntityException("La habitación " + habitacion.getNumero() + " ya alcanzó su capacidad máxima (" + habitacion.getCapacidadMax() + ").");
        }

        // 2. Compatibilidad de género (MIXTO, MASCULINO, FEMENINO)
        if (habitacion.getGenero() != null && !habitacion.getGenero().isBlank() && !"MIXTO".equalsIgnoreCase(habitacion.getGenero())) {
            String generoPart = participante.getGenero();
            if (generoPart == null || !habitacion.getGenero().equalsIgnoreCase(generoPart.trim())) {
                throw new UnprocessableEntityException("El género del participante (" + (generoPart != null ? generoPart : "no definido") + ") no es compatible con el de la habitación (" + habitacion.getGenero() + ").");
            }
        }

        // 3. Rango de edad (edad mínima y máxima)
        if (participante.getFechaNacimiento() != null) {
            int edad = Period.between(participante.getFechaNacimiento(), LocalDate.now()).getYears();
            if (habitacion.getEdadMinima() != null && edad < habitacion.getEdadMinima()) {
                throw new UnprocessableEntityException("El participante tiene " + edad + " años, menor a la edad mínima permitida (" + habitacion.getEdadMinima() + " años) para la habitación " + habitacion.getNumero() + ".");
            }
            if (habitacion.getEdadMaxima() != null && edad > habitacion.getEdadMaxima()) {
                throw new UnprocessableEntityException("El participante tiene " + edad + " años, mayor a la edad máxima permitida (" + habitacion.getEdadMaxima() + " años) para la habitación " + habitacion.getNumero() + ".");
            }
        }

        // 4. Criterios dinámicos
        validarCriteriosDinamicos(participante, habitacion);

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

    private void validarCriteriosDinamicos(ParticipantsEntity p, HabitacionEntity h) {
        if (!CriteriosDinamicosEvaluator.cumpleCriterios(p.getRespuestasDinamicas(), h.getCriteriosDinamicos())) {
            throw new UnprocessableEntityException("El participante no cumple con los criterios dinámicos configurados para la habitación " + h.getNumero() + ".");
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
