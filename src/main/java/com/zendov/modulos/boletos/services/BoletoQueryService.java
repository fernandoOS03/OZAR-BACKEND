package com.zendov.modulos.boletos.services;

import java.util.Objects;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ModuleDisabledException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.boletos.dtos.BoletoParticipanteDTO;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.ModuloEnum;

@Service
public class BoletoQueryService {

    private static final String DEFAULT_POR_CONFIRMAR = "Por confirmar";

    private final ParticipantRepository participantRepository;
    private final EventoRepository eventoRepository;
    private final TenantOwnershipGuard tenantOwnershipGuard;
    private final String nroBusPorDefecto;
    private final String hotelPorDefecto;
    private final String nroHabitacionPorDefecto;
    private final String maestroPorDefecto;
    private final String grupoPorDefecto;

    @Autowired
    public BoletoQueryService(
            ParticipantRepository participantRepository,
            EventoRepository eventoRepository,
            TenantOwnershipGuard tenantOwnershipGuard,
            @Value("${boleto.default.nroBus:Por confirmar}") String nroBusPorDefecto,
            @Value("${boleto.default.hotel:Por confirmar}") String hotelPorDefecto,
            @Value("${boleto.default.nroHabitacion:Por confirmar}") String nroHabitacionPorDefecto,
            @Value("${boleto.default.maestro:Por confirmar}") String maestroPorDefecto,
            @Value("${boleto.default.grupo:Por confirmar}") String grupoPorDefecto) {
        this.participantRepository = Objects.requireNonNull(participantRepository, "participantRepository no puede ser null");
        this.eventoRepository = Objects.requireNonNull(eventoRepository, "eventoRepository no puede ser null");
        this.tenantOwnershipGuard = tenantOwnershipGuard;
        this.nroBusPorDefecto = nroBusPorDefecto != null ? nroBusPorDefecto : DEFAULT_POR_CONFIRMAR;
        this.hotelPorDefecto = hotelPorDefecto != null ? hotelPorDefecto : DEFAULT_POR_CONFIRMAR;
        this.nroHabitacionPorDefecto = nroHabitacionPorDefecto != null ? nroHabitacionPorDefecto : DEFAULT_POR_CONFIRMAR;
        this.maestroPorDefecto = maestroPorDefecto != null ? maestroPorDefecto : DEFAULT_POR_CONFIRMAR;
        this.grupoPorDefecto = grupoPorDefecto != null ? grupoPorDefecto : DEFAULT_POR_CONFIRMAR;
    }

    public BoletoQueryService(
            ParticipantRepository participantRepository,
            EventoRepository eventoRepository,
            TenantOwnershipGuard tenantOwnershipGuard) {
        this(participantRepository, eventoRepository, tenantOwnershipGuard,
                DEFAULT_POR_CONFIRMAR, DEFAULT_POR_CONFIRMAR, DEFAULT_POR_CONFIRMAR,
                DEFAULT_POR_CONFIRMAR, DEFAULT_POR_CONFIRMAR);
    }

    @Transactional(readOnly = true)
    public BoletoParticipanteDTO cargarBoletoParaEmision(UUID participanteId) {
        ParticipantsEntity participante = participantRepository.findById(participanteId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Participante no encontrado: " + participanteId));

        EventoEntity evento = validarYResolverEventoConBoletos();

        if (participante.getEstadoGeneral() != EstadoGeneralEnum.CONFIRMADO
                && participante.getEstadoGeneral() != EstadoGeneralEnum.COMPLETADO) {
            throw new BadRequestException(
                    "El participante con documento '" + participante.getIdentificador() +
                            "' no tiene estado CONFIRMADO o COMPLETADO. Estado actual: "
                            + participante.getEstadoGeneral());
        }

        return mapearADto(participante, evento);
    }

    @Transactional(readOnly = true)
    public BoletoParticipanteDTO cargarBoletoParaPreview(UUID participanteId) {
        ParticipantsEntity participante = participantRepository.findById(participanteId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Participante no encontrado: " + participanteId));

        EventoEntity evento = validarYResolverEventoConBoletos();
        return mapearADto(participante, evento);
    }

    @Transactional(readOnly = true)
    public BoletoParticipanteDTO cargarBoletoParaPreview(ParticipantsEntity participante) {
        Objects.requireNonNull(participante, "participante no puede ser null");
        EventoEntity evento = validarYResolverEventoConBoletos();
        return mapearADto(participante, evento);
    }

    private EventoEntity validarYResolverEventoConBoletos() {
        String tenantId = TenantContext.getCurrentTenant();
        if (tenantId == null || tenantId.equals(TenantContext.DEFAULT_TENANT)) {
            return null;
        }
        if (tenantOwnershipGuard != null) {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.isAuthenticated()
                    && !(auth instanceof AnonymousAuthenticationToken)) {
                tenantOwnershipGuard.assertCurrentUserOwnsTenant(tenantId);
            }
        }
        EventoEntity evento = eventoRepository.findByTenantId(tenantId).orElse(null);
        if (evento != null && !evento.isRequiereBoletos()) {
            throw new ModuleDisabledException(ModuloEnum.BOLETOS);
        }
        return evento;
    }

    private BoletoParticipanteDTO mapearADto(ParticipantsEntity entity, EventoEntity evento) {
        String grupoNombre = grupoPorDefecto;
        String maestroNombre = maestroPorDefecto;

        if (entity.getGrupo() != null) {
            grupoNombre = entity.getGrupo().getNombre();
            if (entity.getGrupo().getMaestro() != null) {
                maestroNombre = entity.getGrupo().getMaestro().getNombres()
                        + " " + entity.getGrupo().getMaestro().getApellidos();
            }
        }

        return new BoletoParticipanteDTO(
                entity,
                nroBusPorDefecto,
                hotelPorDefecto,
                nroHabitacionPorDefecto,
                maestroNombre,
                grupoNombre,
                evento);
    }
}
