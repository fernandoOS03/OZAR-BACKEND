package com.goodNews.genesis.modulos.viajes.listeners;

import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.participantes.dtos.ParticipanteRegistroDTO;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.modulos.participantes.utils.CodigoViajeGenerator;
import com.goodNews.genesis.modulos.viajes.entities.TravelInformationEntity;
import com.goodNews.genesis.modulos.viajes.repositories.TravelInformationRepository;
import com.goodNews.genesis.modulos.viajes.services.ViajeService;
import com.goodNews.genesis.shared.enums.EstadoTransporteEnum;
import com.goodNews.genesis.shared.events.ParticipanteRegistradoEvent;
import com.goodNews.genesis.modulos.participantes.services.ParticipantStateContextService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.goodNews.genesis.core.security.services.EventModuleCapabilityService;
import com.goodNews.genesis.shared.enums.ModuloEnum;

@Slf4j
@Component
@RequiredArgsConstructor
public class ViajesEventListener {

    private final TravelInformationRepository travelInformationRepository;
    private final ViajeService viajeService;
    private final EventoRepository eventoRepository;
    private final ParticipantRepository participantRepository;
    private final ParticipantStateContextService participantStateContextService;
    private final EventModuleCapabilityService moduleCapabilityService;

    @EventListener
    @Transactional
    public void onParticipanteRegistrado(ParticipanteRegistradoEvent event) {
        EventoEntity evento = event.getEventoId() != null 
                ? eventoRepository.findById(event.getEventoId()).orElse(null) 
                : null;

        if (evento != null && !moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.VIAJES)) {
            // El evento NO requiere viajes → marcar estado como NO_APLICA
            ParticipantsEntity participante = participantRepository.findById(event.getParticipanteId()).orElse(null);
            if (participante != null) {
                participante.setEstadoTransporte(EstadoTransporteEnum.NO_APLICA);
                participantStateContextService.recalcularEstado(participante, evento);
                participantRepository.save(participante);
                log.info("Evento no requiere viajes. Participante {} marcado como NO_APLICA en transporte.", 
                        event.getParticipanteId());
            }
            return;
        }

        // El evento SÍ requiere viajes → garantizar código de viaje e inicializar entidad de transporte
        ParticipantsEntity participante = participantRepository.findById(event.getParticipanteId()).orElse(null);
        if (participante == null) {
            log.warn("No se encontró el participante {} para procesar viaje", event.getParticipanteId());
            return;
        }

        if (participante.getCodigoViaje() == null) {
            participante.setCodigoViaje(CodigoViajeGenerator.generar());
            log.info("Código de viaje generado para participante {}: {}", participante.getId(), participante.getCodigoViaje());
        }

        TravelInformationEntity infoViaje = travelInformationRepository.findByParticipanteId(participante.getId())
                .orElseGet(() -> {
                    TravelInformationEntity nuevo = new TravelInformationEntity();
                    nuevo.setParticipante(participante);
                    return nuevo;
                });

        ParticipanteRegistroDTO dto = event.getDto();

        if (dto != null && dto.viaje() != null && dto.viaje().tipoTransporte() != null) {
            com.goodNews.genesis.modulos.participantes.dtos.ViajeRegistroDTO viajeDto = dto.viaje();

            if (tieneDatosViaje(viajeDto)) {
                viajeService.validarTransporte(viajeDto);
            }

            infoViaje.setTipoTransporte(viajeDto.tipoTransporte());
            infoViaje.setEmpresaTransporte(viajeDto.empresaTransporte());
            infoViaje.setNroVuelo(viajeDto.nroVuelo());
            infoViaje.setFechaLlegada(viajeDto.fechaLlegada());
            infoViaje.setFechaIda(viajeDto.fechaIda());
            infoViaje.setBoletoUrl(viajeDto.boletoUrl());
            infoViaje.setLugarLlegada(viajeDto.lugarLlegada());

            infoViaje = travelInformationRepository.save(infoViaje);
            participante.setTravelInformation(infoViaje);
            participante.setEstadoTransporte(EstadoTransporteEnum.ASIGNADO);
            log.info("Información de viaje registrada como ASIGNADO para participante {}", participante.getId());
        } else {
            infoViaje = travelInformationRepository.save(infoViaje);
            participante.setTravelInformation(infoViaje);
            participante.setEstadoTransporte(EstadoTransporteEnum.PENDIENTE);
            log.info("Entidad de viaje inicializada como PENDIENTE para participante {}", participante.getId());
        }

        if (evento != null) {
            participantStateContextService.recalcularEstado(participante, evento);
        }
        participantRepository.save(participante);
    }

    private boolean tieneDatosViaje(com.goodNews.genesis.modulos.viajes.dtos.ViajeData dto) {
        return dto.tipoTransporte() != null
                || (dto.empresaTransporte() != null && !dto.empresaTransporte().isBlank())
                || (dto.nroVuelo() != null && !dto.nroVuelo().isBlank())
                || dto.fechaLlegada() != null
                || dto.fechaIda() != null
                || (dto.boletoUrl() != null && !dto.boletoUrl().isBlank())
                || (dto.lugarLlegada() != null && !dto.lugarLlegada().isBlank());
    }
}
