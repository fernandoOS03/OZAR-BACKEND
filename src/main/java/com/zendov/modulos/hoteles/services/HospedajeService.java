package com.zendov.modulos.hoteles.services;

import java.time.LocalDate;
import java.time.Period;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.exceptions.UnprocessableEntityException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.hoteles.entities.HabitacionEntity;
import com.zendov.modulos.hoteles.repositories.HabitacionRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.EstadoHospedajeEnum;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.shared.utils.CriteriosDinamicosEvaluator;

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
    private final ParticipantStateContextService participantStateContextService;

    public void asignarManual(UUID participanteId, UUID habitacionId) {
        ParticipantsEntity participante = participantRepository.findById(participanteId)
                .orElseThrow(() -> new ResourceNotFoundException("Participante no encontrado"));

        HabitacionEntity habitacion = habitacionRepository.findByIdForUpdate(habitacionId)
                .orElseThrow(() -> new ResourceNotFoundException("Habitación no encontrada"));

        if (participante.getEstadoGeneral() != EstadoGeneralEnum.CONFIRMADO &&
                participante.getEstadoGeneral() != EstadoGeneralEnum.COMPLETADO) {
            throw new BadRequestException(
                    "El participante debe estar CONFIRMADO para poder asignarle una habitación.");
        }

        // 1. Capacidad máxima de la habitación (bajo bloqueo PESSIMISTIC_WRITE)
        long ocupacion = participantRepository.countByHabitacionId(habitacionId);
        if (ocupacion >= habitacion.getCapacidadMax()) {
            throw new UnprocessableEntityException("La habitación " + habitacion.getNumero()
                    + " ya alcanzó su capacidad máxima (" + habitacion.getCapacidadMax() + ").");
        }

        // 2-4. Género, rango de edad y criterios dinámicos
        validarElegibilidadHabitacion(participante, habitacion);

        participante.setHabitacion(habitacion);
        participante.setEstadoHospedaje(EstadoHospedajeEnum.ASIGNADO);

        recalcularEstadoGeneral(participante);
        participantRepository.save(participante);

        log.info("Participante {} asignado a habitación {} (hotel {})",
                participanteId, habitacion.getNumero(),
                habitacion.getHotel() != null ? habitacion.getHotel().getNombre() : "N/A");
    }

    public void asignarGrupoAHabitacion(java.util.UUID grupoId, java.util.UUID habitacionId) {
        HabitacionEntity habitacion = habitacionRepository.findByIdForUpdate(habitacionId)
                .orElseThrow(() -> new ResourceNotFoundException("Habitacion no encontrada"));

        java.util.List<ParticipantsEntity> miembros = participantRepository.findByGrupoId(grupoId);
        if (miembros.isEmpty()) {
            throw new BadRequestException("El grupo no existe o no tiene participantes.");
        }

        java.util.List<ParticipantsEntity> paraAsignar = miembros.stream()
                .filter(p -> p.getHabitacion() == null)
                .filter(p -> p.getEstadoGeneral() == EstadoGeneralEnum.CONFIRMADO
                        || p.getEstadoGeneral() == EstadoGeneralEnum.COMPLETADO)
                .toList();

        if (paraAsignar.isEmpty()) {
            throw new BadRequestException("No hay miembros elegibles (sin habitacion y CONFIRMADOS) en el grupo.");
        }

        long ocupacionActual = participantRepository.countByHabitacionId(habitacionId);
        if (ocupacionActual + paraAsignar.size() > habitacion.getCapacidadMax()) {
            throw new BadRequestException("La habitacion no tiene capacidad suficiente. Disponibles: "
                    + (habitacion.getCapacidadMax() - ocupacionActual) + ", Elegibles: " + paraAsignar.size());
        }

        for (ParticipantsEntity p : paraAsignar) {
            validarElegibilidadHabitacion(p, habitacion);
            p.setHabitacion(habitacion);
            p.setEstadoHospedaje(EstadoHospedajeEnum.ASIGNADO);
        }


        String tenantId = TenantContext.getCurrentTenant();
        EventoEntity evento = (tenantId != null && !tenantId.equals(TenantContext.DEFAULT_TENANT))
                ? eventoRepository.findByTenantId(tenantId).orElse(null)
                : null;
        if (evento != null) {
            paraAsignar.forEach(p -> participantStateContextService.recalcularEstado(p, evento));
        }
        participantRepository.saveAll(paraAsignar);

        log.info("Asignado grupo {} ({} miembros) a habitacion {}", grupoId, paraAsignar.size(),
                habitacion.getNumero());
    }

    public void desasignar(UUID participanteId) {
        ParticipantsEntity participante = participantRepository.findById(participanteId)
                .orElseThrow(() -> new ResourceNotFoundException("Participante no encontrado"));

        if (participante.getHabitacion() == null) {
            throw new BadRequestException("El participante no tiene habitación asignada.");
        }

        participante.setHabitacion(null);
        participante.setEstadoHospedaje(EstadoHospedajeEnum.PENDIENTE);

        recalcularEstadoGeneral(participante);
        participantRepository.save(participante);

        log.info("Participante {} desasignado de su habitación.", participanteId);
    }

    private void validarElegibilidadHabitacion(ParticipantsEntity participante, HabitacionEntity habitacion) {
        // Compatibilidad de género (MIXTO, MASCULINO, FEMENINO)
        if (habitacion.getGenero() != null && !habitacion.getGenero().isBlank()
                && !"MIXTO".equalsIgnoreCase(habitacion.getGenero())) {
            String generoPart = participante.getGenero();
            if (generoPart == null || !habitacion.getGenero().equalsIgnoreCase(generoPart.trim())) {
                throw new UnprocessableEntityException(
                        "El género del participante (" + (generoPart != null ? generoPart : "no definido")
                                + ") no es compatible con el de la habitación (" + habitacion.getGenero() + ").");
            }
        }

        // Rango de edad (edad mínima y máxima)
        if (participante.getFechaNacimiento() != null) {
            int edad = Period.between(participante.getFechaNacimiento(), LocalDate.now()).getYears();
            if (habitacion.getEdadMinima() != null && edad < habitacion.getEdadMinima()) {
                throw new UnprocessableEntityException("El participante tiene " + edad
                        + " años, menor a la edad mínima permitida (" + habitacion.getEdadMinima()
                        + " años) para la habitación " + habitacion.getNumero() + ".");
            }
            if (habitacion.getEdadMaxima() != null && edad > habitacion.getEdadMaxima()) {
                throw new UnprocessableEntityException("El participante tiene " + edad
                        + " años, mayor a la edad máxima permitida (" + habitacion.getEdadMaxima()
                        + " años) para la habitación " + habitacion.getNumero() + ".");
            }
        }

        // Criterios dinámicos
        validarCriteriosDinamicos(participante, habitacion);
    }

    private void validarCriteriosDinamicos(ParticipantsEntity p, HabitacionEntity h) {
        if (!CriteriosDinamicosEvaluator.cumpleCriterios(p.getRespuestasDinamicas(), h.getCriteriosDinamicos())) {
            throw new UnprocessableEntityException(
                    "El participante no cumple con los criterios dinámicos configurados para la habitación "
                            + h.getNumero() + ".");
        }
    }

    private void recalcularEstadoGeneral(ParticipantsEntity participante) {
        String tenantId = TenantContext.getCurrentTenant();
        if (tenantId != null && !tenantId.equals(TenantContext.DEFAULT_TENANT)) {
            eventoRepository.findByTenantId(tenantId)
                    .ifPresent(evento -> participantStateContextService.recalcularYNotificar(participante, evento));
        }
    }
}
