package com.zendov.modulos.viajes.listeners;

import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.participantes.dtos.ParticipanteRegistroDTO;
import com.zendov.modulos.viajes.dtos.ViajeRegistroDTO;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.shared.utils.CredentialCodeGenerator;
import com.zendov.modulos.viajes.entities.TravelInformationEntity;
import com.zendov.modulos.viajes.repositories.TravelInformationRepository;
import com.zendov.modulos.viajes.services.ViajeService;
import com.zendov.shared.enums.EstadoTransporteEnum;
import com.zendov.shared.events.ParticipanteRegistradoEvent;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.core.annotation.Order;
import org.springframework.transaction.annotation.Transactional;

import com.zendov.core.security.services.EventModuleCapabilityService;
import com.zendov.shared.enums.ModuloEnum;

@Slf4j
@Component
@Order(10)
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
        EventoEntity evento = event.getEvento() != null
                ? event.getEvento()
                : (event.getEventoId() != null
                        ? eventoRepository.findById(event.getEventoId()).orElse(null)
                        : null);

        ParticipantsEntity participante = event.getParticipante() != null
                ? event.getParticipante()
                : participantRepository.findById(event.getParticipanteId()).orElse(null);

        if (evento != null && !moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.VIAJES)) {
            // El evento NO requiere viajes → marcar estado como NO_APLICA
            if (participante != null) {
                participante.setEstadoTransporte(EstadoTransporteEnum.NO_APLICA);
                if (!event.isConsolidarEstadoEnOrigen()) {
                    participantStateContextService.recalcularEstado(participante, evento);
                    participantRepository.save(participante);
                }
                log.info("Evento no requiere viajes. Participante {} marcado como NO_APLICA en transporte.",
                        event.getParticipanteId());
            }
            return;
        }

        // El evento SÍ requiere viajes → garantizar código de viaje e inicializar
        // entidad de transporte
        if (participante == null) {
            log.warn("No se encontró el participante {} para procesar viaje", event.getParticipanteId());
            return;
        }

        if (participante.getCodigoViaje() == null || participante.getCodigoViaje().isBlank()) {
            String nuevoCodigo = CredentialCodeGenerator.generar();
            int actualizados = participantRepository.asignarCodigoSiNoExiste(participante.getId(), nuevoCodigo);
            if (actualizados > 0) {
                participante.setCodigoViaje(nuevoCodigo);
            } else {
                participantRepository.findById(participante.getId()).ifPresent(pDb -> {
                    if (pDb.getCodigoViaje() != null && !pDb.getCodigoViaje().isBlank()) {
                        participante.setCodigoViaje(pDb.getCodigoViaje());
                    } else {
                        participante.setCodigoViaje(nuevoCodigo);
                    }
                });
                if (participante.getCodigoViaje() == null || participante.getCodigoViaje().isBlank()) {
                    participante.setCodigoViaje(nuevoCodigo);
                }
            }
            log.info("Código de viaje generado para participante {}: {}", participante.getId(), participante.getCodigoViaje());
        }

        TravelInformationEntity infoViaje = event.isConsolidarEstadoEnOrigen()
                ? crearNuevaInfoViaje(participante)
                : travelInformationRepository.findByParticipanteId(participante.getId())
                        .orElseGet(() -> crearNuevaInfoViaje(participante));

        ParticipanteRegistroDTO dto = event.getDto();

        if (dto != null && dto.viaje() != null && dto.viaje().tipoTransporte() != null) {
            ViajeRegistroDTO viajeDto = dto.viaje();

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

        if (!event.isConsolidarEstadoEnOrigen()) {
            if (evento != null) {
                participantStateContextService.recalcularEstado(participante, evento);
            }
            participantRepository.save(participante);
        }
    }

    private TravelInformationEntity crearNuevaInfoViaje(ParticipantsEntity participante) {
        TravelInformationEntity nuevo = new TravelInformationEntity();
        nuevo.setParticipante(participante);
        return nuevo;
    }

    private boolean tieneDatosViaje(com.zendov.modulos.viajes.dtos.ViajeData dto) {
        return dto.tipoTransporte() != null
                || (dto.empresaTransporte() != null && !dto.empresaTransporte().isBlank())
                || (dto.nroVuelo() != null && !dto.nroVuelo().isBlank())
                || dto.fechaLlegada() != null
                || dto.fechaIda() != null
                || (dto.boletoUrl() != null && !dto.boletoUrl().isBlank())
                || (dto.lugarLlegada() != null && !dto.lugarLlegada().isBlank());
    }
}
