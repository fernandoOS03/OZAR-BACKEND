package com.zendov.modulos.viajes.services;

import java.util.List;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import java.util.Set;
import java.util.ArrayList;
import org.springframework.transaction.annotation.Transactional;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.SafeAssetUrlValidator;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.viajes.dtos.ActualizarViajeDTO;
import com.zendov.modulos.viajes.dtos.VerificacionResponseDTO;
import com.zendov.modulos.viajes.dtos.VerificarViajeDTO;
import com.zendov.modulos.viajes.dtos.ViajeAdminDTO;
import com.zendov.modulos.viajes.dtos.ViajeData;
import com.zendov.modulos.viajes.entities.TravelInformationEntity;
import com.zendov.modulos.viajes.repositories.TravelInformationRepository;
import com.zendov.modulos.viajes.strategies.ValidadorTransporteStrategy;
import com.zendov.shared.enums.EstadoTransporteEnum;
import com.zendov.shared.enums.TipoDisparadorEnum;
import com.zendov.shared.events.CorreoDisparadorEvent;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;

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
    // C-03: Validador de URL segura para prevenir SSRF y almacenamiento de URLs arbitrarias
    private final SafeAssetUrlValidator safeAssetUrlValidator;
    // C-02: Defensa en profundidad de ownership para evitar acceso cross-tenant
    private final TenantOwnershipGuard tenantOwnershipGuard;

    public void validarTransporte(ViajeData dto) {
        if (dto == null) {
            return;
        }

        if (dto.boletoUrl() != null && !dto.boletoUrl().isBlank()) {
            if (safeAssetUrlValidator != null && !safeAssetUrlValidator.isValid(dto.boletoUrl())) {
                throw new BadRequestException("La URL del boleto no es válida o no pertenece al dominio autorizado");
            }
        }

        if (dto.tipoTransporte() == null) {
            return;
        }

        ValidadorTransporteStrategy validador = validadores.stream()
                .filter(v -> v.aplicarPara(dto.tipoTransporte()))
                .findFirst()
                .orElseThrow(() -> new BadRequestException("El tipo de transporte no es valido"));

        validador.validar(dto);
    }

        private static final Set<String> PROPIEDADES_ORDENABLES = Set.of(
            "id",
            "codigoViaje",
            "estadoGeneral",
            "estadoTransporte",
            "fechaRegistro",
            "createdAt",
            "updatedAt"
    );

    private Sort sanitizeSort(Sort sort) {
        if (sort == null || sort.isUnsorted()) {
            return Sort.by(Sort.Direction.ASC, "createdAt");
        }
        List<Sort.Order> ordenesValidos = new ArrayList<>();
        for (Sort.Order order : sort) {
            if (PROPIEDADES_ORDENABLES.contains(order.getProperty())) {
                ordenesValidos.add(order);
            }
        }
        if (ordenesValidos.isEmpty()) {
            return Sort.by(Sort.Direction.ASC, "createdAt");
        }
        return Sort.by(ordenesValidos);
    }

    private ViajeAdminDTO mapToViajeAdminDTO(ParticipantsEntity p) {
        TravelInformationEntity t = p.getTravelInformation();
        return new ViajeAdminDTO(
                p.getId(),
                p.getNombreCompleto(),
                p.getNroDocumento(),
                p.getCodigoViaje(),
                t != null ? t.getTipoTransporte() : null,
                t != null ? t.getEmpresaTransporte() : null,
                t != null ? t.getNroVuelo() : null,
                t != null ? t.getLugarLlegada() : null,
                t != null ? t.getFechaLlegada() : null,
                t != null ? t.getFechaIda() : null,
                p.getEstadoTransporte(),
                t != null ? t.getBoletoUrl() : null
        );
    }

    @Transactional(readOnly = true)
    public List<ViajeAdminDTO> listarViajes() {
        tenantOwnershipGuard.assertCurrentUserOwnsTenant(TenantContext.getCurrentTenant());
        Pageable bounded = PageRequest.of(0, 100, sanitizeSort(null));
        Page<ParticipantsEntity> page = participantRepository.findAllWithTravelInformation(bounded);
        List<ParticipantsEntity> participantes = (page != null)
                ? page.getContent()
                : participantRepository.findAllWithRelations();
        if (participantes.size() > 100) {
            participantes = participantes.subList(0, 100);
        }
        return participantes.stream()
                .map(this::mapToViajeAdminDTO)
                .toList();
    }

    @Transactional(readOnly = true)
    public Page<ViajeAdminDTO> listarViajesPaginado(Pageable pageable) {
        tenantOwnershipGuard.assertCurrentUserOwnsTenant(TenantContext.getCurrentTenant());
        int maxPageSize = (pageable != null && pageable.getPageSize() > 0)
                ? Math.min(pageable.getPageSize(), 100)
                : 100;
        int pageNumber = pageable != null ? pageable.getPageNumber() : 0;
        Sort sort = pageable != null ? sanitizeSort(pageable.getSort()) : Sort.by(Sort.Direction.ASC, "createdAt");
        Pageable bounded = PageRequest.of(pageNumber, maxPageSize, sort);
        return participantRepository.findAllWithTravelInformation(bounded)
                .map(this::mapToViajeAdminDTO);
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

        // C-03: Validar boletoUrl antes de persistir para prevenir almacenamiento
        // de URLs arbitrarias que luego son renderizadas por el administrador.
        if (dto.boletoUrl() != null && !dto.boletoUrl().isBlank()) {
            if (safeAssetUrlValidator != null && !safeAssetUrlValidator.isValid(dto.boletoUrl())) {
                throw new BadRequestException("La URL del boleto no es válida o no pertenece al dominio autorizado");
            }
        }

        ParticipantsEntity participanteExistente = participantRepository.findById(participanteId)
                .orElseThrow(() -> new ResourceNotFoundException("El participante no existe"));

        // Seguridad (AUTH-02): Exigir verificación de posesión (nroDocumento + codigoViaje)
        String codParticipante = participanteExistente.getCodigoViaje();
        boolean codigoCoincide = codParticipante != null && dto.codigoViaje() != null && (
                codParticipante.trim().equalsIgnoreCase(dto.codigoViaje().trim())
                || codParticipante.trim().replace("-", "").equalsIgnoreCase(dto.codigoViaje().trim().replace("-", ""))
        );
        if (dto.nroDocumento() == null || dto.codigoViaje() == null
                || participanteExistente.getNroDocumento() == null
                || !participanteExistente.getNroDocumento().trim().equalsIgnoreCase(dto.nroDocumento().trim())
                || !codigoCoincide) {
            log.warn("[ViajeService] Intento no autorizado de actualizar viaje para participante {}: credenciales erróneas", participanteId);
            throw new AccessDeniedException("Acceso denegado: credenciales de viaje inválidas para el participante indicado");
        }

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
                            evento.getId(),
                            evento.getTenantId()));
        }

        return new ActualizarViajeDTO(
                datosGuardados.getId(),
                dto.nroDocumento(),
                dto.codigoViaje(),
                datosGuardados.getTipoTransporte(),
                datosGuardados.getEmpresaTransporte(),
                datosGuardados.getNroVuelo(),
                datosGuardados.getLugarLlegada(),
                datosGuardados.getFechaLlegada(),
                datosGuardados.getFechaIda(),
                datosGuardados.getBoletoUrl());
    }
}
