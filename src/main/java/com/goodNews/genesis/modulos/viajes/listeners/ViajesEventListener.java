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
import com.goodNews.genesis.shared.services.EstadoGeneralService;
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
    private final EstadoGeneralService estadoGeneralService;
    private final EventModuleCapabilityService moduleCapabilityService;

    @EventListener
    @Transactional
    public void onParticipanteRegistrado(ParticipanteRegistradoEvent event) {
        // Verificar si el evento requiere viajes
        EventoEntity evento = eventoRepository.findById(event.getEventoId()).orElse(null);

        if (evento != null && !moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.VIAJES)) {
            // El evento NO requiere viajes → marcar estado como NO_APLICA
            ParticipantsEntity participante = participantRepository.findById(event.getParticipanteId()).orElse(null);
            if (participante != null) {
                participante.setEstadoTransporte(EstadoTransporteEnum.NO_APLICA);
                estadoGeneralService.recalcular(participante, evento);
                participantRepository.save(participante);
                log.info("Evento no requiere viajes. Participante {} marcado como NO_APLICA en transporte.", 
                        event.getParticipanteId());
            }
            return;
        }

        // El evento SÍ requiere viajes → asignar código de viaje y procesar datos
        ParticipantsEntity participante = participantRepository.findById(event.getParticipanteId()).orElse(null);
        if (participante != null && participante.getCodigoViaje() == null) {
            participante.setCodigoViaje(CodigoViajeGenerator.generar());
            participantRepository.save(participante);
            log.info("Código de viaje generado para participante {}", event.getParticipanteId());
        }

        ParticipanteRegistroDTO dto = event.getDto();

        if (dto.viaje() != null && dto.viaje().tipoTransporte() != null) {
            com.goodNews.genesis.modulos.participantes.dtos.ViajeRegistroDTO viajeDto = dto.viaje();
            
            if (tieneDatosViaje(viajeDto)) {
                viajeService.validarTransporte(viajeDto);
            }

            ParticipantsEntity participanteRef = new ParticipantsEntity();
            participanteRef.setId(event.getParticipanteId());

            TravelInformationEntity infoViaje = new TravelInformationEntity();
            infoViaje.setParticipante(participanteRef);
            infoViaje.setTipoTransporte(viajeDto.tipoTransporte());
            infoViaje.setEmpresaTransporte(viajeDto.empresaTransporte());
            infoViaje.setNroVuelo(viajeDto.nroVuelo());
            infoViaje.setFechaLlegada(viajeDto.fechaLlegada());
            infoViaje.setFechaIda(viajeDto.fechaIda());
            infoViaje.setBoletoUrl(viajeDto.boletoUrl());
            infoViaje.setLugarLlegada(viajeDto.lugarLlegada());

            travelInformationRepository.save(infoViaje);
            log.info("Información de viaje creada para participante {}", event.getParticipanteId());
        }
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
