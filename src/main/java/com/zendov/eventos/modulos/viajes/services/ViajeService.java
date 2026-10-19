package com.zendov.eventos.modulos.viajes.services;

import java.util.List;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.zendov.eventos.core.exceptions.BadRequestException;
import com.zendov.eventos.core.exceptions.ResourceNotFoundException;
import com.zendov.eventos.core.multitenancy.TenantContext;
import com.zendov.eventos.modulos.eventos.entities.EventoEntity;
import com.zendov.eventos.modulos.eventos.repositories.EventoRepository;
import com.zendov.eventos.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.eventos.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.eventos.modulos.viajes.dtos.ActualizarViajeDTO;
import com.zendov.eventos.modulos.viajes.dtos.VerificacionResponseDTO;
import com.zendov.eventos.modulos.viajes.dtos.VerificarViajeDTO;
import com.zendov.eventos.modulos.viajes.dtos.ViajeData;
import com.zendov.eventos.modulos.viajes.entities.TravelInformationEntity;
import com.zendov.eventos.modulos.viajes.repositories.TravelInformationRepository;
import com.zendov.eventos.modulos.viajes.strategies.ValidadorTransporteStrategy;
import com.zendov.eventos.shared.enums.EstadoTransporteEnum;
import com.zendov.eventos.shared.enums.TipoDisparadorEnum;
import com.zendov.eventos.shared.events.CorreoDisparadorEvent;
import com.zendov.eventos.modulos.participantes.services.ParticipantStateContextService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class ViajeService {

    private final TravelInformationRepository travelInformationRepository;
    private final ParticipantRepository participantRepository;
    private final EventoRepository eventoRepository;
    private final List<ValidadorTransporteStrategy> validadores;
    private final ParticipantStateContextService participantStateContextService;
    private final ApplicationEventPublisher applicationEventPublisher;

    public void validarTransporte(ViajeData dto) {
        if (dto == null || dto.tipoTransporte() == null) {
            return;
        }

        ValidadorTransporteStrategy validador = validadores.stream()
                .filter(v -> v.aplicarPara(dto.tipoTransporte()))
                .findFirst()
                .orElseThrow(() -> new BadRequestException("El tipo de transporte no es valido"));

        validador.validar(dto);
    }

    @Transactional(readOnly = true)
    public VerificacionResponseDTO verificarCodigoViaje(VerificarViajeDTO dto) {
        ParticipantsEntity participante = participantRepository
                .findByNroDocumentoAndCodigoViaje(dto.nroDocumento(), dto.codigoViaje().toUpperCase())
                .orElseThrow(() -> new BadRequestException("Número de documento o código incorrecto"));
        return new VerificacionResponseDTO(participante.getId(), participante.getNombres());
    }

    public ActualizarViajeDTO actualizarViajeParticipante(ActualizarViajeDTO dto, UUID participanteId) {
        validarTransporte(dto);

        ParticipantsEntity participanteExistente = participantRepository.findById(participanteId)
                .orElseThrow(() -> new ResourceNotFoundException("El participante no existe"));

        TravelInformationEntity infoViaje = travelInformationRepository.findByParticipanteId(participanteId)
                .orElseGet(() -> {
                    TravelInformationEntity nuevoViaje = new TravelInformationEntity();
                    nuevoViaje.setParticipante(participanteExistente);
                    return nuevoViaje;
                });

        infoViaje.setTipoTransporte(dto.tipoTransporte());
        infoViaje.setEmpresaTransporte(dto.empresaTransporte());
        infoViaje.setNroVuelo(dto.nroVuelo());
        infoViaje.setFechaLlegada(dto.fechaLlegada());
        infoViaje.setFechaIda(dto.fechaIda());
        infoViaje.setBoletoUrl(dto.boletoUrl());
        infoViaje.setLugarLlegada(dto.lugarLlegada());

        TravelInformationEntity datosGuardados = travelInformationRepository.save(infoViaje);

        participanteExistente.setEstadoTransporte(EstadoTransporteEnum.ASIGNADO);

        String tenantId = TenantContext.getCurrentTenant();
        EventoEntity evento = (tenantId != null && !tenantId.equals(TenantContext.DEFAULT_TENANT))
                ? eventoRepository.findByTenantId(tenantId).orElse(null)
                : null;

        if (evento != null) {
            participantStateContextService.recalcularYNotificar(participanteExistente, evento);
        }
        participantRepository.save(participanteExistente);

        if (evento != null) {
            applicationEventPublisher.publishEvent(
                new CorreoDisparadorEvent(
                    this,
                    TipoDisparadorEnum.CONFIRMACION_TRANSPORTE,
                    participanteExistente.getId(),
                    evento.getId()
                )
            );
        }

        return new ActualizarViajeDTO(
                datosGuardados.getId(),
                datosGuardados.getTipoTransporte(),
                datosGuardados.getEmpresaTransporte(),
                datosGuardados.getNroVuelo(),
                datosGuardados.getLugarLlegada(),
                datosGuardados.getFechaLlegada(),
                datosGuardados.getFechaIda(),
                datosGuardados.getBoletoUrl()
        );
    }
}
