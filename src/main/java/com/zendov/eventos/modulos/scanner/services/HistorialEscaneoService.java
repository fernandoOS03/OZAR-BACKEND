package com.zendov.eventos.modulos.scanner.services;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.zendov.eventos.core.exceptions.ResourceNotFoundException;
import com.zendov.eventos.core.multitenancy.TenantRunner;
import com.zendov.eventos.modulos.eventos.entities.EventoEntity;
import com.zendov.eventos.modulos.eventos.repositories.EventoRepository;
import com.zendov.eventos.modulos.scanner.dtos.BeneficioEstadoDTO;
import com.zendov.eventos.modulos.scanner.dtos.HistorialEscaneoProjection;
import com.zendov.eventos.modulos.scanner.dtos.ParticipanteHistorialDTO;
import com.zendov.eventos.modulos.scanner.repositories.EscaneoRepository;


@Service
public class HistorialEscaneoService {

    private final EventoRepository eventoRepository;
    private final EscaneoRepository escaneoRepository;
    private final TenantRunner tenantRunner;

    public HistorialEscaneoService(EventoRepository eventoRepository, EscaneoRepository escaneoRepository, TenantRunner tenantRunner) {
        this.eventoRepository = eventoRepository;
        this.escaneoRepository = escaneoRepository;
        this.tenantRunner = tenantRunner;
    }

    @Transactional(readOnly = true)
    public List<ParticipanteHistorialDTO> obtenerHistorialEventos(UUID eventoId) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        return tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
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
                            benList
                    );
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
                            fila.getStaffNombre()
                    ));
                }
            }

            return new ArrayList<>(partMap.values());
        });
    }
}
