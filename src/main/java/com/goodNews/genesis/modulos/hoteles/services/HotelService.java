package com.goodNews.genesis.modulos.hoteles.services;

import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.goodNews.genesis.core.exceptions.BadRequestException;
import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.modulos.hoteles.dtos.HabitacionRequestDTO;
import com.goodNews.genesis.modulos.hoteles.dtos.HabitacionResponseDTO;
import com.goodNews.genesis.modulos.hoteles.dtos.HotelRequestDTO;
import com.goodNews.genesis.modulos.hoteles.dtos.HotelResponseDTO;
import com.goodNews.genesis.modulos.hoteles.entities.HabitacionEntity;
import com.goodNews.genesis.modulos.hoteles.entities.HotelEntity;
import com.goodNews.genesis.modulos.hoteles.repositories.HabitacionRepository;
import com.goodNews.genesis.modulos.hoteles.repositories.HotelRepository;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.core.multitenancy.TenantContext;
import com.goodNews.genesis.modulos.grupos.dtos.AsignacionResultadoDTO;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.shared.services.EstadoGeneralService;
import com.goodNews.genesis.shared.enums.EstadoGeneralEnum;
import com.goodNews.genesis.shared.enums.EstadoHospedajeEnum;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
@Slf4j
public class HotelService {

    private final HotelRepository hotelRepository;
    private final HabitacionRepository habitacionRepository;
    private final ParticipantRepository participantRepository;
    private final EventoRepository eventoRepository;
    private final EstadoGeneralService estadoGeneralService;

    public List<HotelResponseDTO> listarTodos() {
        return hotelRepository.findAll().stream()
                .map(HotelResponseDTO::new)
                .collect(Collectors.toList());
    }

    public HotelResponseDTO obtenerPorId(UUID id) {
        HotelEntity hotel = hotelRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Hotel no encontrado"));
        return new HotelResponseDTO(hotel);
    }

    @Transactional
    public HotelResponseDTO crearHotel(HotelRequestDTO dto) {
        HotelEntity hotel = new HotelEntity();
        hotel.setNombre(dto.nombre());
        hotel.setDireccion(dto.direccion());

        HotelEntity guardado = hotelRepository.save(hotel);

        if (dto.habitaciones() != null && !dto.habitaciones().isEmpty()) {
            List<HabitacionEntity> habitaciones = dto.habitaciones().stream()
                    .map(hDto -> mapearHabitacion(hDto, guardado))
                    .collect(Collectors.toList());
            habitacionRepository.saveAll(habitaciones);
            guardado.setHabitaciones(habitaciones);
        }

        return new HotelResponseDTO(guardado);
    }

    @Transactional
    public HotelResponseDTO actualizarHotel(UUID id, HotelRequestDTO dto) {
        HotelEntity hotel = hotelRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Hotel no encontrado"));

        hotel.setNombre(dto.nombre());
        hotel.setDireccion(dto.direccion());

        if (dto.habitaciones() != null) {
            // Reconciliación inteligente de habitaciones
            Map<String, HabitacionEntity> existentesPorNumero = hotel.getHabitaciones().stream()
                    .collect(Collectors.toMap(h -> h.getNumero().trim().toUpperCase(), h -> h, (h1, h2) -> h1));

            List<HabitacionEntity> habitacionesFinales = new ArrayList<>();
            List<HabitacionEntity> paraEliminar = new ArrayList<>();

            // 1. Actualizar existentes o crear nuevas
            for (HabitacionRequestDTO hDto : dto.habitaciones()) {
                String num = hDto.numero().trim().toUpperCase();
                HabitacionEntity hab = existentesPorNumero.remove(num);
                if (hab != null) {
                    // Actualizar campos
                    hab.setCapacidadMax(hDto.capacidadMax());
                    hab.setGenero(hDto.genero());
                    hab.setEdadMinima(hDto.edadMinima());
                    hab.setEdadMaxima(hDto.edadMaxima());
                    hab.setCriteriosDinamicos(hDto.criteriosDinamicos() != null ? hDto.criteriosDinamicos() : new HashMap<>());
                    habitacionesFinales.add(hab);
                } else {
                    // Nueva habitación
                    HabitacionEntity nueva = mapearHabitacion(hDto, hotel);
                    habitacionesFinales.add(nueva);
                }
            }

            // 2. Las que quedaron en existentesPorNumero fueron removidas por el usuario
            for (HabitacionEntity sobrante : existentesPorNumero.values()) {
                long ocupados = participantRepository.countByHabitacionId(sobrante.getId());
                if (ocupados > 0) {
                    throw new BadRequestException(
                            "No se puede eliminar la habitación " + sobrante.getNumero() +
                            " porque tiene " + ocupados + " participantes asignados. Desasígnalos primero.");
                }
                paraEliminar.add(sobrante);
            }

            if (!paraEliminar.isEmpty()) {
                habitacionRepository.deleteAll(paraEliminar);
                hotel.getHabitaciones().removeAll(paraEliminar);
            }

            habitacionRepository.saveAll(habitacionesFinales);
            hotel.getHabitaciones().clear();
            hotel.getHabitaciones().addAll(habitacionesFinales);
        }

        return new HotelResponseDTO(hotelRepository.save(hotel));
    }

    @Transactional
    public HabitacionResponseDTO agregarHabitacion(UUID hotelId, HabitacionRequestDTO dto) {
        HotelEntity hotel = hotelRepository.findById(hotelId)
                .orElseThrow(() -> new ResourceNotFoundException("Hotel no encontrado"));

        boolean yaExiste = hotel.getHabitaciones().stream()
                .anyMatch(h -> h.getNumero().trim().equalsIgnoreCase(dto.numero().trim()));

        if (yaExiste) {
            throw new BadRequestException("Ya existe una habitación con el número " + dto.numero() + " en este hotel.");
        }

        HabitacionEntity nueva = mapearHabitacion(dto, hotel);
        HabitacionEntity guardada = habitacionRepository.save(nueva);
        hotel.getHabitaciones().add(guardada);

        return new HabitacionResponseDTO(guardada);
    }

    @Transactional
    public HabitacionResponseDTO actualizarHabitacion(UUID hotelId, UUID habitacionId, HabitacionRequestDTO dto) {
        HabitacionEntity habitacion = habitacionRepository.findById(habitacionId)
                .orElseThrow(() -> new ResourceNotFoundException("Habitación no encontrada"));

        if (!habitacion.getHotel().getId().equals(hotelId)) {
            throw new BadRequestException("La habitación no pertenece al hotel especificado.");
        }

        long ocupados = participantRepository.countByHabitacionId(habitacionId);
        if (dto.capacidadMax() < ocupados) {
            throw new BadRequestException(
                    "No puedes reducir la capacidad a " + dto.capacidadMax() +
                    " porque la habitación tiene actualmente " + ocupados + " huéspedes asignados.");
        }

        habitacion.setNumero(dto.numero().trim());
        habitacion.setCapacidadMax(dto.capacidadMax());
        habitacion.setGenero(dto.genero());
        habitacion.setEdadMinima(dto.edadMinima());
        habitacion.setEdadMaxima(dto.edadMaxima());
        habitacion.setCriteriosDinamicos(dto.criteriosDinamicos() != null ? dto.criteriosDinamicos() : new HashMap<>());

        return new HabitacionResponseDTO(habitacionRepository.save(habitacion));
    }

    @Transactional
    public void eliminarHabitacion(UUID hotelId, UUID habitacionId) {
        HabitacionEntity habitacion = habitacionRepository.findById(habitacionId)
                .orElseThrow(() -> new ResourceNotFoundException("Habitación no encontrada"));

        if (!habitacion.getHotel().getId().equals(hotelId)) {
            throw new BadRequestException("La habitación no pertenece al hotel especificado.");
        }

        long ocupados = participantRepository.countByHabitacionId(habitacionId);
        if (ocupados > 0) {
            throw new BadRequestException(
                    "No se puede eliminar la habitación " + habitacion.getNumero() +
                    " porque tiene " + ocupados + " participantes asignados. Desasígnalos primero.");
        }

        habitacionRepository.delete(habitacion);
    }

    @Transactional
    public void eliminarHotel(UUID id) {
        if (!hotelRepository.existsById(id)) {
            throw new ResourceNotFoundException("Hotel no encontrado");
        }
        hotelRepository.deleteById(id);
    }

    /**
     * Asignación masiva automática de habitaciones.
     */
    @Transactional
    public AsignacionResultadoDTO asignarHabitacionesMasivo() {
        List<ParticipantsEntity> sinHabitacion = participantRepository.findByHabitacionIsNull();
        log.info("Iniciando asignación masiva de hoteles. Participantes sin habitación: {}", sinHabitacion.size());

        List<ParticipantsEntity> asignados = new ArrayList<>();
        List<UUID> noAsignados = new ArrayList<>();

        // Cargar TODAS las habitaciones una sola vez antes del bucle (evita N+1)
        List<HabitacionEntity> todasLasHabitaciones = habitacionRepository.findAll();

        // Conteo de ocupación en memoria para no hacer queries adicionales en el bucle
        Map<UUID, Long> ocupacionPorHabitacion = new HashMap<>();
        for (HabitacionEntity h : todasLasHabitaciones) {
            long ocupacion = participantRepository.countByHabitacionId(h.getId());
            ocupacionPorHabitacion.put(h.getId(), ocupacion);
        }

        for (ParticipantsEntity participante : sinHabitacion) {
            if (participante.getEstadoGeneral() != EstadoGeneralEnum.CONFIRMADO) {
                noAsignados.add(participante.getId());
                continue;
            }

            if (participante.getGenero() == null) {
                noAsignados.add(participante.getId());
                continue;
            }

            int edad = 0;
            if (participante.getFechaNacimiento() != null) {
                edad = Period.between(participante.getFechaNacimiento(), LocalDate.now()).getYears();
            }

            final int edadFinal = edad;

            // Filtrar y ordenar habitaciones candidatas en memoria
            HabitacionEntity habitacionElegida = todasLasHabitaciones.stream()
                    .filter(h -> {
                        // Filtro género
                        boolean matchGenero = h.getGenero() == null
                                || h.getGenero().equalsIgnoreCase("MIXTO")
                                || h.getGenero().equalsIgnoreCase(participante.getGenero());
                        if (!matchGenero) return false;

                        // Filtro edad
                        if (h.getEdadMinima() != null && edadFinal < h.getEdadMinima()) return false;
                        if (h.getEdadMaxima() != null && edadFinal > h.getEdadMaxima()) return false;

                        // Filtro capacidad (usando conteo en memoria)
                        long ocupacion = ocupacionPorHabitacion.getOrDefault(h.getId(), 0L);
                        if (ocupacion >= h.getCapacidadMax()) return false;

                        // Filtro criterios dinámicos
                        return cumpleCriteriosDinamicos(participante, h);
                    })
                    // Estrategia de compactación: habitación más llena con espacio disponible
                    .min(Comparator.comparingLong(
                            (HabitacionEntity h) -> h.getCapacidadMax() - ocupacionPorHabitacion.getOrDefault(h.getId(), 0L)))
                    .orElse(null);

            if (habitacionElegida != null) {
                participante.setHabitacion(habitacionElegida);
                participante.setEstadoHospedaje(EstadoHospedajeEnum.ASIGNADO);
                asignados.add(participante);
                // Actualizar conteo en memoria para las siguientes iteraciones
                ocupacionPorHabitacion.merge(habitacionElegida.getId(), 1L, Long::sum);
            } else {
                noAsignados.add(participante.getId());
            }
        }

        if (!asignados.isEmpty()) {
            participantRepository.saveAll(asignados);
            asignados.forEach(this::recalcularEstadoGeneral);
        }

        log.info("Asignación masiva Hoteles completada. Asignados: {}, Sin habitación: {}",
                asignados.size(), noAsignados.size());
        return new AsignacionResultadoDTO(asignados.size(), noAsignados.size(), noAsignados);
    }

    // =========================================================
    // Helpers privados
    // =========================================================

    private boolean cumpleCriteriosDinamicos(ParticipantsEntity p, HabitacionEntity h) {
        if (h.getCriteriosDinamicos() == null || h.getCriteriosDinamicos().isEmpty()) {
            return true;
        }
        Map<String, Object> respuestas = p.getRespuestasDinamicas();
        if (respuestas == null) return false;

        for (Map.Entry<String, Object> entry : h.getCriteriosDinamicos().entrySet()) {
            String llave = entry.getKey();
            Object valorEsperado = entry.getValue();
            if (valorEsperado == null || valorEsperado.toString().trim().isEmpty()) continue;
            Object valorParticipante = respuestas.get(llave);
            if (valorParticipante == null
                    || !valorEsperado.toString().equalsIgnoreCase(valorParticipante.toString())) {
                return false;
            }
        }
        return true;
    }

    private void recalcularEstadoGeneral(ParticipantsEntity participante) {
        String tenantId = TenantContext.getCurrentTenant();
        EventoEntity evento = (tenantId != null && !tenantId.equals(TenantContext.DEFAULT_TENANT))
                ? eventoRepository.findByTenantId(tenantId).orElse(null)
                : null;
        if (evento != null) {
            estadoGeneralService.recalcular(participante, evento);
        }
    }

    private HabitacionEntity mapearHabitacion(HabitacionRequestDTO dto, HotelEntity hotel) {
        HabitacionEntity hab = new HabitacionEntity();
        hab.setHotel(hotel);
        hab.setNumero(dto.numero().trim());
        hab.setCapacidadMax(dto.capacidadMax());
        hab.setGenero(dto.genero());
        hab.setEdadMinima(dto.edadMinima());
        hab.setEdadMaxima(dto.edadMaxima());
        hab.setCriteriosDinamicos(dto.criteriosDinamicos() != null ? dto.criteriosDinamicos() : new HashMap<>());
        return hab;
    }
}
