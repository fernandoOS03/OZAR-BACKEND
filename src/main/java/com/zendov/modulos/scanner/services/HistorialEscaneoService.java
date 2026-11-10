package com.zendov.modulos.scanner.services;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.scanner.dtos.BeneficioEstadoDTO;
import com.zendov.modulos.scanner.dtos.HistorialEscaneoProjection;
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

    @Autowired
    public HistorialEscaneoService(
            EventoRepository eventoRepository,
            EscaneoRepository escaneoRepository,
            TenantRunner tenantRunner,
            @Autowired(required = false) ParticipantRepository participantRepository,
            @Autowired(required = false) BeneficioRepository beneficioRepository) {
        this.eventoRepository = eventoRepository;
        this.escaneoRepository = escaneoRepository;
        this.tenantRunner = tenantRunner;
        this.participantRepository = participantRepository;
        this.beneficioRepository = beneficioRepository;
    }

    public HistorialEscaneoService(EventoRepository eventoRepository, EscaneoRepository escaneoRepository,
            TenantRunner tenantRunner) {
        this(eventoRepository, escaneoRepository, tenantRunner, null, null);
    }

    @Transactional(readOnly = true)
    public Page<ParticipanteHistorialDTO> obtenerHistorialEventosPaginado(UUID eventoId, Pageable pageable) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        int boundedSize = Math.min(pageable != null ? pageable.getPageSize() : 50, 100);
        int pageNumber = pageable != null ? pageable.getPageNumber() : 0;
        Pageable bounded = PageRequest.of(pageNumber, boundedSize);

        return tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
            if (participantRepository != null && beneficioRepository != null) {
                Page<ParticipantsEntity> page = participantRepository.findAllActiveOrderByCreatedAtAsc(bounded);
                List<BeneficioEntity> beneficios = beneficioRepository.findByEstadoTrueOrderByOrdenAsc();
                List<ParticipanteHistorialDTO> dtos = armarHistorial(page.getContent(), beneficios);
                return new PageImpl<>(dtos, bounded, page.getTotalElements());
            }
            List<ParticipanteHistorialDTO> todos = ejecutarHistorialLegacy();
            int start = (int) bounded.getOffset();
            int end = Math.min(start + bounded.getPageSize(), todos.size());
            List<ParticipanteHistorialDTO> sub = start < todos.size() ? todos.subList(start, end) : List.of();
            return new PageImpl<>(sub, bounded, todos.size());
        });
    }

    @Transactional(readOnly = true)
    public List<ParticipanteHistorialDTO> obtenerHistorialEventos(UUID eventoId) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        return tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
            if (participantRepository != null && beneficioRepository != null) {
                List<ParticipantsEntity> participantes = participantRepository.findAllActiveOrderByCreatedAtAsc();
                if (participantes.size() > 100) {
                    participantes = participantes.subList(0, 100);
                }
                List<BeneficioEntity> beneficios = beneficioRepository.findByEstadoTrueOrderByOrdenAsc();
                return armarHistorial(participantes, beneficios);
            }
            return ejecutarHistorialLegacy();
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

    private List<ParticipanteHistorialDTO> ejecutarHistorialLegacy() {
        List<HistorialEscaneoProjection> filas = escaneoRepository.findHistorialCompleto();

        Map<UUID, ParticipanteHistorialDTO> partMap = new LinkedHashMap<>();
        Map<UUID, List<BeneficioEstadoDTO>> benMap = new LinkedHashMap<>();

        for (HistorialEscaneoProjection fila : filas) {
            UUID partId = fila.getParticipanteId();
            if (!partMap.containsKey(partId)) {
                List<BeneficioEstadoDTO> benList = new ArrayList<>();
                benMap.put(partId, benList);
                ParticipanteHistorialDTO dto = new ParticipanteHistorialDTO(
                        partId,
                        fila.getNombres(),
                        fila.getApellidos(),
                        fila.getNroDocumento(),
                        fila.getEmail(),
                        fila.getCodigoViaje(),
                        fila.getEstadoGeneral(),
                        benList);
                partMap.put(partId, dto);
            }

            if (fila.getBeneficioId() != null) {
                boolean entregado = (fila.getEscaneoId() != null);
                benMap.get(partId).add(new BeneficioEstadoDTO(
                        fila.getBeneficioId(),
                        fila.getBeneficioNombre(),
                        fila.getBeneficioOrden(),
                        entregado,
                        fila.getFechaEscaneo(),
                        fila.getStaffNombre()));
            }
        }

        return new ArrayList<>(partMap.values());
    }
}
