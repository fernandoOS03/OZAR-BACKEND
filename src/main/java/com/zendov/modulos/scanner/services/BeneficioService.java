package com.zendov.modulos.scanner.services;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.scanner.dtos.ActualizarBeneficioRequestDTO;
import com.zendov.modulos.scanner.dtos.BeneficioResponseDTO;
import com.zendov.modulos.scanner.dtos.CrearBeneficioRequestDTO;
import com.zendov.modulos.scanner.entities.BeneficioEntity;
import com.zendov.modulos.scanner.repositories.BeneficioRepository;

@Service
public class BeneficioService {

    private final BeneficioRepository beneficioRepository;
    private final EventoRepository eventoRepository;
    private final TenantRunner tenantRunner;

    public BeneficioService(BeneficioRepository beneficioRepository, EventoRepository eventoRepository,
            TenantRunner tenantRunner) {
        this.beneficioRepository = beneficioRepository;
        this.eventoRepository = eventoRepository;
        this.tenantRunner = tenantRunner;
    }

    @Transactional
    public BeneficioResponseDTO crearBeneficio(UUID eventoId, CrearBeneficioRequestDTO request) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        return tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
            BeneficioEntity beneficio = new BeneficioEntity();
            beneficio.setNombre(request.nombre());
            beneficio.setOrden(request.orden());
            beneficio.setEstado(true);

            BeneficioEntity guardado = beneficioRepository.save(beneficio);
            return mapToDTO(guardado, evento);
        });
    }

    @Transactional(readOnly = true)
    public List<BeneficioResponseDTO> listarPorEvento(UUID eventoId) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        return tenantRunner.runInTenantContext(evento.getTenantId(),
                () -> beneficioRepository.findAllByOrderByOrdenAsc()
                        .stream()
                        .map(b -> mapToDTO(b, evento))
                        .toList());
    }

    @Transactional(readOnly = true)
    public List<BeneficioResponseDTO> listarActivosPorEvento(UUID eventoId) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        return tenantRunner.runInTenantContext(evento.getTenantId(),
                () -> beneficioRepository.findByEstadoTrueOrderByOrdenAsc()
                        .stream()
                        .map(b -> mapToDTO(b, evento))
                        .toList());
    }

    @Transactional
    public BeneficioResponseDTO actualizarBeneficio(UUID id, ActualizarBeneficioRequestDTO request) {
        BeneficioEntity beneficio = beneficioRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Beneficio no encontrado con ID: " + id));

        beneficio.setNombre(request.nombre());
        beneficio.setOrden(request.orden());
        if (request.estado() != null) {
            beneficio.setEstado(request.estado());
        }

        BeneficioEntity actualizado = beneficioRepository.save(beneficio);
        return mapToDTO(actualizado, null);
    }

    @Transactional
    public void desactivarBeneficio(UUID id) {
        BeneficioEntity beneficio = beneficioRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Beneficio no encontrado con ID: " + id));
        beneficio.setEstado(false);
        beneficioRepository.save(beneficio);
    }

    private BeneficioResponseDTO mapToDTO(BeneficioEntity entidad, EventoEntity evento) {
        return new BeneficioResponseDTO(
                entidad.getId(),
                entidad.getNombre(),
                entidad.getOrden(),
                entidad.getEstado(),
                evento != null ? evento.getId() : null,
                evento != null ? evento.getNombre() : null);
    }
}
