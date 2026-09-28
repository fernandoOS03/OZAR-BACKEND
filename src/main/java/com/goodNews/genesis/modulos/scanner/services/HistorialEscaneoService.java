package com.goodNews.genesis.modulos.scanner.services;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.core.multitenancy.TenantRunner;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.modulos.scanner.dtos.BeneficioEstadoDTO;
import com.goodNews.genesis.modulos.scanner.dtos.ParticipanteHistorialDTO;
import com.goodNews.genesis.modulos.scanner.entities.BeneficioEntity;
import com.goodNews.genesis.modulos.scanner.entities.EscaneoEntity;
import com.goodNews.genesis.modulos.scanner.repositories.BeneficioRepository;
import com.goodNews.genesis.modulos.scanner.repositories.EscaneoRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class HistorialEscaneoService {

    private final EventoRepository eventoRepository;
    private final BeneficioRepository beneficioRepository;
    private final ParticipantRepository participantRepository;
    private final EscaneoRepository escaneoRepository;
    private final TenantRunner tenantRunner;

    @Transactional(readOnly = true)
    public List<ParticipanteHistorialDTO> obtenerHistorialEventos(UUID eventoId) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        return tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
            List<BeneficioEntity> beneficios = beneficioRepository.findByEventoIdOrderByOrdenAsc(eventoId);

            List<ParticipantsEntity> participantes = participantRepository.findAll();

            List<EscaneoEntity> escaneos = escaneoRepository.findByEventoIdWithFetch(eventoId);

            Map<String, EscaneoEntity> escaneoMap = escaneos.stream()
                    .filter(e -> Boolean.TRUE.equals(e.getEstado()))
                    .collect(Collectors.toMap(
                            e -> e.getParticipanteId() + "_" + e.getBeneficio().getId(),
                            e -> e,
                            (e1, e2) -> e1
                    ));

            List<ParticipanteHistorialDTO> resultado = new ArrayList<>();
            for (ParticipantsEntity p : participantes) {
                List<BeneficioEstadoDTO> beneficiosEstado = new ArrayList<>();
                for (BeneficioEntity b : beneficios) {
                    String key = p.getId() + "_" + b.getId();
                    EscaneoEntity escaneo = escaneoMap.get(key);

                    boolean entregado = escaneo != null;
                    beneficiosEstado.add(new BeneficioEstadoDTO(
                            b.getId(),
                            b.getNombre(),
                            b.getOrden(),
                            entregado,
                            entregado ? escaneo.getFechaEscaneo() : null,
                            (entregado && escaneo.getStaff() != null) ? escaneo.getStaff().getNombreCompleto() : null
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
                        beneficiosEstado
                ));
            }

            return resultado;
        });
    }
}
