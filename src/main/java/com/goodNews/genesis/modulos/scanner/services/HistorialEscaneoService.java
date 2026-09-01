package com.goodNews.genesis.modulos.scanner.services;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.core.multitenancy.TenantContext;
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

    /**
     * Obtiene la matriz de historial de escaneos para todos los participantes de un evento.
     * Conmuta al schema del tenant del evento para consultar participantes y cruza la
     * información con los registros de la tabla EscaneoEntity y BeneficioEntity.
     *
     * @param eventoId UUID del evento
     * @return Lista de DTOs con participantes y la matriz de sus beneficios
     */
    @Transactional(readOnly = true)
    public List<ParticipanteHistorialDTO> obtenerHistorialEventos(UUID eventoId) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        String tenantAnterior = TenantContext.getCurrentTenant();
        try {
            TenantContext.setCurrentTenant(evento.getTenantId());

            // 1. Obtener beneficios activos del evento ordenados por 'orden' ASC
            List<BeneficioEntity> beneficios = beneficioRepository.findByEventoIdOrderByOrdenAsc(eventoId);

            // 2. Obtener la lista de participantes en el esquema del tenant
            List<ParticipantsEntity> participantes = participantRepository.findAll();

            // 3. Obtener los escaneos usando JOIN FETCH explícito en el repositorio
            List<EscaneoEntity> escaneos = escaneoRepository.findByEventoIdWithFetch(eventoId);

            // Mapa para búsqueda rápida por combinación "participanteId_beneficioId"
            Map<String, EscaneoEntity> escaneoMap = escaneos.stream()
                    .filter(e -> Boolean.TRUE.equals(e.getEstado()))
                    .collect(Collectors.toMap(
                            e -> e.getParticipante().getId() + "_" + e.getBeneficio().getId(),
                            e -> e,
                            (e1, e2) -> e1
                    ));

            // 4. Armar la matriz de participantes y sus beneficios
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
        } finally {
            if (tenantAnterior != null) {
                TenantContext.setCurrentTenant(tenantAnterior);
            } else {
                TenantContext.clear();
            }
        }
    }
}
