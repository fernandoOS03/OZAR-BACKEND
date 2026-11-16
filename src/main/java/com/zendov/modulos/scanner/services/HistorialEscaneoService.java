package com.zendov.modulos.scanner.services;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.scanner.dtos.BeneficioEstadoDTO;
import com.zendov.modulos.scanner.dtos.ParticipanteHistorialDTO;
import com.zendov.modulos.scanner.entities.BeneficioEntity;
import com.zendov.modulos.scanner.entities.EscaneoEntity;
import com.zendov.modulos.scanner.repositories.BeneficioRepository;
import com.zendov.modulos.scanner.repositories.EscaneoRepository;

@Service
public class HistorialEscaneoService {

    private final EventoRepository eventoRepository;
    private final EscaneoRepository escaneoRepository;
    private final TenantRunner tenantRunner;
    private final ParticipantRepository participantRepository;
    private final BeneficioRepository beneficioRepository;

    public HistorialEscaneoService(
            EventoRepository eventoRepository,
            EscaneoRepository escaneoRepository,
            TenantRunner tenantRunner,
            ParticipantRepository participantRepository,
            BeneficioRepository beneficioRepository) {
        this.eventoRepository = eventoRepository;
        this.escaneoRepository = escaneoRepository;
        this.tenantRunner = tenantRunner;
        this.participantRepository = participantRepository;
        this.beneficioRepository = beneficioRepository;
    }

    public Page<ParticipanteHistorialDTO> obtenerHistorialEventosPaginado(
            UUID eventoId, String search, Pageable pageable) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));
        int boundedSize = Math.min(pageable != null ? pageable.getPageSize() : 50, 100);
        int pageNumber = pageable != null ? pageable.getPageNumber() : 0;
        Pageable bounded = PageRequest.of(pageNumber, boundedSize);

        return tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
            Page<ParticipantsEntity> page = participantRepository
                    .findConfirmadosParaScannerPaginado(
                            search == null || search.isBlank() ? null : search.trim(),
                            bounded);
            List<ParticipantsEntity> participantes = page != null ? page.getContent() : List.of();
            long total = page != null ? page.getTotalElements() : 0;
            List<BeneficioEntity> beneficios = beneficioRepository.findByEstadoTrueOrderByOrdenAsc();
            return new PageImpl<>(
                    armarHistorial(participantes, beneficios),
                    bounded,
                    total);
        });
    }

    public List<ParticipanteHistorialDTO> obtenerHistorialEventos(UUID eventoId) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        return tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
            Page<ParticipantsEntity> page = participantRepository
                    .findConfirmadosParaScannerPaginado(null, PageRequest.of(0, 100));
            List<ParticipantsEntity> participantes = page != null ? page.getContent() : List.of();
            List<BeneficioEntity> beneficios = beneficioRepository.findByEstadoTrueOrderByOrdenAsc();
            return armarHistorial(participantes, beneficios);
        });
    }

    private List<ParticipanteHistorialDTO> armarHistorial(List<ParticipantsEntity> participantes, List<BeneficioEntity> beneficios) {
        if (participantes.isEmpty()) {
            return List.of();
        }

        List<UUID> partIds = participantes.stream().map(ParticipantsEntity::getId).toList();
        List<EscaneoEntity> escaneos = escaneoRepository.findByParticipanteIdIn(partIds);

        Map<UUID, Map<UUID, EscaneoEntity>> escaneosPorParticipante = new HashMap<>();
        for (EscaneoEntity e : escaneos) {
            UUID pId = e.getParticipante() != null ? e.getParticipante().getId() : null;
            UUID bId = e.getBeneficio() != null ? e.getBeneficio().getId() : null;
            if (pId != null && bId != null) {
                escaneosPorParticipante.computeIfAbsent(pId, k -> new HashMap<>()).put(bId, e);
            }
        }

        List<ParticipanteHistorialDTO> resultado = new ArrayList<>(participantes.size());
        for (ParticipantsEntity p : participantes) {
            Map<UUID, EscaneoEntity> escaneosDelPart = escaneosPorParticipante.getOrDefault(p.getId(), Map.of());
            List<BeneficioEstadoDTO> benList = new ArrayList<>(beneficios.size());
            for (BeneficioEntity b : beneficios) {
                EscaneoEntity escaneo = escaneosDelPart.get(b.getId());
                boolean entregado = (escaneo != null);
                benList.add(new BeneficioEstadoDTO(
                        b.getId(),
                        b.getNombre(),
                        b.getOrden(),
                        entregado,
                        escaneo != null ? escaneo.getFechaEscaneo() : null,
                        escaneo != null && escaneo.getStaff() != null ? escaneo.getStaff().getNombreCompleto() : null
                ));
            }

            resultado.add(new ParticipanteHistorialDTO(
                    p.getId(),
                    p.getNombres(),
                    p.getApellidos(),
                    p.getIdentificador(),
                    p.getEmail(),
                    p.getCodigoViaje(),
                    p.getEstadoGeneral() != null ? p.getEstadoGeneral().name() : null,
                    benList
            ));
        }
        return resultado;
    }

}
