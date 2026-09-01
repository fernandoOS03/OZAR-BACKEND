package com.goodNews.genesis.modulos.scanner.services;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.scanner.dtos.ActualizarBeneficioRequestDTO;
import com.goodNews.genesis.modulos.scanner.dtos.BeneficioResponseDTO;
import com.goodNews.genesis.modulos.scanner.dtos.CrearBeneficioRequestDTO;
import com.goodNews.genesis.modulos.scanner.entities.BeneficioEntity;
import com.goodNews.genesis.modulos.scanner.repositories.BeneficioRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class BeneficioService {

    private final BeneficioRepository beneficioRepository;
    private final EventoRepository eventoRepository;

    /**
     * Crear un nuevo beneficio asignado a un evento.
     * Carga explícitamente el EventoEntity desde la base de datos para mapear
     * eventoId y eventoNombre en el DTO de respuesta y evitar valores nulos.
     */
    @Transactional
    public BeneficioResponseDTO crearBeneficio(UUID eventoId, CrearBeneficioRequestDTO request) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        BeneficioEntity beneficio = new BeneficioEntity();
        beneficio.setNombre(request.nombre());
        beneficio.setOrden(request.orden());
        beneficio.setEstado(true);
        beneficio.setEvento(evento);

        BeneficioEntity guardado = beneficioRepository.save(beneficio);
        return mapToDTO(guardado);
    }

    /**
     * Listar todos los beneficios pertenecientes a un evento (activos e inactivos).
     */
    @Transactional(readOnly = true)
    public List<BeneficioResponseDTO> listarPorEvento(UUID eventoId) {
        if (!eventoRepository.existsById(eventoId)) {
            throw new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId);
        }
        return beneficioRepository.findByEventoIdOrderByOrdenAsc(eventoId)
                .stream()
                .map(this::mapToDTO)
                .toList();
    }

    /**
     * Listar únicamente los beneficios activos (estado = true) de un evento.
     */
    @Transactional(readOnly = true)
    public List<BeneficioResponseDTO> listarActivosPorEvento(UUID eventoId) {
        if (!eventoRepository.existsById(eventoId)) {
            throw new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId);
        }
        return beneficioRepository.findActivosByEventoIdOrderByOrdenAsc(eventoId)
                .stream()
                .map(this::mapToDTO)
                .toList();
    }

    /**
     * Actualizar un beneficio existente (nombre, orden, estado).
     */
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
        return mapToDTO(actualizado);
    }

    /**
     * Borrado lógico: desactiva el beneficio (estado = false) sin eliminar el registro
     * físicamente de la base de datos para salvaguardar el historial de escaneos.
     */
    @Transactional
    public void desactivarBeneficio(UUID id) {
        BeneficioEntity beneficio = beneficioRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Beneficio no encontrado con ID: " + id));
        beneficio.setEstado(false);
        beneficioRepository.save(beneficio);
    }

    /**
     * Mapea un BeneficioEntity a BeneficioResponseDTO.
     * Garantiza que la información del evento relacionado sea explícitamente mapeada.
     */
    private BeneficioResponseDTO mapToDTO(BeneficioEntity entidad) {
        EventoEntity evento = entidad.getEvento();
        return new BeneficioResponseDTO(
                entidad.getId(),
                entidad.getNombre(),
                entidad.getOrden(),
                entidad.getEstado(),
                evento != null ? evento.getId() : null,
                evento != null ? evento.getNombre() : null
        );
    }
}
