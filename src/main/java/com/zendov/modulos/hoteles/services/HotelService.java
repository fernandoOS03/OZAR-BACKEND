package com.zendov.modulos.hoteles.services;

import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.modulos.hoteles.dtos.HabitacionRequestDTO;
import com.zendov.modulos.hoteles.dtos.HabitacionResponseDTO;
import com.zendov.modulos.hoteles.dtos.HotelRequestDTO;
import com.zendov.modulos.hoteles.dtos.HotelResponseDTO;
import com.zendov.modulos.hoteles.entities.HabitacionEntity;
import com.zendov.modulos.hoteles.entities.HotelEntity;
import com.zendov.modulos.hoteles.repositories.HabitacionRepository;
import com.zendov.modulos.hoteles.repositories.HotelRepository;
import com.zendov.modulos.hoteles.repositories.HotelListadoProjection;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.modulos.hoteles.dtos.AsignacionHabitacionesResultadoDTO;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.shared.utils.CriteriosDinamicosEvaluator;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.EstadoHospedajeEnum;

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
    private final ParticipantStateContextService participantStateContextService;
    private final JdbcTemplate jdbcTemplate;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.zendov.core.security.guards.TenantOwnershipGuard tenantOwnershipGuard;

    private void assertOwnership() {
        String currentTenant = TenantContext.getCurrentTenant();
        if (tenantOwnershipGuard != null && currentTenant != null && !TenantContext.DEFAULT_TENANT.equalsIgnoreCase(currentTenant)) {
            tenantOwnershipGuard.assertCurrentUserOwnsTenant(currentTenant);
        }
    }

    public List<HotelResponseDTO> listarTodos() {
        assertOwnership();
        Map<UUID, HotelResponseDTO> hoteles = new LinkedHashMap<>();
        for (HotelListadoProjection row : hotelRepository.findAllForListing()) {
            HotelResponseDTO hotel = hoteles.computeIfAbsent(row.getHotelId(),
                    id -> new HotelResponseDTO(id, row.getNombre(), row.getDireccion(), new ArrayList<>()));
            if (row.getHabitacionId() != null) {
                hotel.habitaciones().add(new HabitacionResponseDTO(
                        row.getHabitacionId(),
                        row.getHotelId(),
                        row.getNumero(),
                        row.getCapacidadMax(),
                        row.getGenero(),
                        row.getEdadMinima(),
                        row.getEdadMaxima(),
                        row.getCriteriosDinamicos(),
                        row.getOcupacionActual()));
            }
        }
        return new ArrayList<>(hoteles.values());
    }

    public HotelResponseDTO obtenerPorId(UUID id) {
        assertOwnership();
        HotelEntity hotel = hotelRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Hotel no encontrado"));
        return new HotelResponseDTO(hotel, obtenerOcupacionPorHotel(id));
    }

    @Transactional
    public HotelResponseDTO crearHotel(HotelRequestDTO dto) {
        assertOwnership();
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

        return new HotelResponseDTO(guardado, Map.of());
    }

    @Transactional
    public HotelResponseDTO actualizarHotel(UUID id, HotelRequestDTO dto) {
        assertOwnership();
        HotelEntity hotel = hotelRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Hotel no encontrado"));

        hotel.setNombre(dto.nombre());
        hotel.setDireccion(dto.direccion());

        if (dto.habitaciones() != null) {
            Map<String, HabitacionEntity> existentesPorNumero = hotel.getHabitaciones().stream()
                    .collect(Collectors.toMap(h -> h.getNumero().trim().toUpperCase(), h -> h, (h1, h2) -> h1));

            List<HabitacionEntity> habitacionesFinales = new ArrayList<>();
            List<HabitacionEntity> paraEliminar = new ArrayList<>();

            for (HabitacionRequestDTO hDto : dto.habitaciones()) {
                String num = hDto.numero().trim().toUpperCase();
                HabitacionEntity hab = existentesPorNumero.remove(num);
                if (hab != null) {
                    hab.setCapacidadMax(hDto.capacidadMax());
                    hab.setGenero(hDto.genero());
                    hab.setEdadMinima(hDto.edadMinima());
                    hab.setEdadMaxima(hDto.edadMaxima());
                    hab.setCriteriosDinamicos(
                            hDto.criteriosDinamicos() != null ? hDto.criteriosDinamicos() : new HashMap<>());
                    habitacionesFinales.add(hab);
                } else {
                    HabitacionEntity nueva = mapearHabitacion(hDto, hotel);
                    habitacionesFinales.add(nueva);
                }
            }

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

        return new HotelResponseDTO(hotelRepository.save(hotel), obtenerOcupacionPorHotel(id));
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

        return new HabitacionResponseDTO(guardada, 0);
    }

    @Transactional
    public HabitacionResponseDTO actualizarHabitacion(UUID hotelId, UUID habitacionId, HabitacionRequestDTO dto) {
        HabitacionEntity habitacion = habitacionRepository.findByIdForUpdate(habitacionId)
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

        return new HabitacionResponseDTO(habitacionRepository.save(habitacion), Math.toIntExact(ocupados));
    }

    @Transactional
    public void eliminarHabitacion(UUID hotelId, UUID habitacionId) {
        HabitacionEntity habitacion = habitacionRepository.findByIdForUpdate(habitacionId)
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
        assertOwnership();
        HotelEntity hotel = hotelRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Hotel no encontrado"));
        habitacionRepository.findByHotelIdForUpdate(id);
        long ocupados = habitacionRepository.countParticipantesAsignadosByHotelId(id);
        if (ocupados > 0) {
            throw new BadRequestException(
                    "No se puede eliminar el hotel porque tiene " + ocupados
                            + " participante(s) asignado(s) en sus habitaciones. Desasígnalos primero.");
        }
        hotelRepository.delete(hotel);
    }

    @Transactional
    public AsignacionHabitacionesResultadoDTO asignarHabitacionesMasivo() {
        assertOwnership();
        if (jdbcTemplate != null) {
            jdbcTemplate.execute("SELECT pg_advisory_xact_lock(hashtext(COALESCE(current_schema(), 'public') || ':asignacion_habitaciones'))");
        }
        List<ParticipantsEntity> sinHabitacion = participantRepository.findByHabitacionIsNullAndEstadoGeneralIn(
                List.of(EstadoGeneralEnum.CONFIRMADO, EstadoGeneralEnum.COMPLETADO));
        log.info("Iniciando asignación masiva de hoteles. Participantes sin habitación: {}", sinHabitacion.size());

        List<ParticipantsEntity> asignados = new ArrayList<>();
        List<UUID> noAsignados = new ArrayList<>();

        List<HabitacionEntity> todasLasHabitaciones = habitacionRepository.findAllForUpdate();

        Map<UUID, Long> ocupacionPorHabitacion = new HashMap<>();
        for (HabitacionEntity h : todasLasHabitaciones) {
            ocupacionPorHabitacion.put(h.getId(), 0L);
        }
        for (ParticipantRepository.HabitacionOcupacionProjection res : participantRepository.countParticipantesPorHabitacion()) {
            UUID habId = res.getHabitacionId();
            Long count = res.getOcupacionActual();
            if (habId != null && count != null) {
                ocupacionPorHabitacion.put(habId, count);
            }
        }

        for (ParticipantsEntity participante : sinHabitacion) {
            if (participante.getEstadoGeneral() != EstadoGeneralEnum.CONFIRMADO
                    && participante.getEstadoGeneral() != EstadoGeneralEnum.COMPLETADO) {
                noAsignados.add(participante.getId());
                continue;
            }

            if (participante.getGenero() == null || participante.getFechaNacimiento() == null) {
                noAsignados.add(participante.getId());
                log.debug("Saltando participante {} para hotel — datos incompletos (género o fecha de nacimiento nula)",
                        participante.getId());
                continue;
            }

            int edad = Period.between(participante.getFechaNacimiento(), LocalDate.now()).getYears();
            final int edadFinal = edad;

            HabitacionEntity habitacionElegida = todasLasHabitaciones.stream()
                    .filter(h -> {
                        boolean matchGenero = h.getGenero() == null
                                || h.getGenero().equalsIgnoreCase("MIXTO")
                                || h.getGenero().equalsIgnoreCase(participante.getGenero());
                        if (!matchGenero)
                            return false;

                        if (h.getEdadMinima() != null && edadFinal < h.getEdadMinima())
                            return false;
                        if (h.getEdadMaxima() != null && edadFinal > h.getEdadMaxima())
                            return false;

                        long ocupacion = ocupacionPorHabitacion.getOrDefault(h.getId(), 0L);
                        if (ocupacion >= h.getCapacidadMax())
                            return false;

                        return cumpleCriteriosDinamicos(participante, h);
                    })
                    .min(Comparator.comparingLong(
                            (HabitacionEntity h) -> h.getCapacidadMax()
                                    - ocupacionPorHabitacion.getOrDefault(h.getId(), 0L)))
                    .orElse(null);

            if (habitacionElegida != null) {
                participante.setHabitacion(habitacionElegida);
                participante.setEstadoHospedaje(EstadoHospedajeEnum.ASIGNADO);
                asignados.add(participante);
                ocupacionPorHabitacion.merge(habitacionElegida.getId(), 1L, Long::sum);
            } else {
                noAsignados.add(participante.getId());
            }
        }

        if (!asignados.isEmpty()) {

            String tenantId = TenantContext.getCurrentTenant();
            EventoEntity evento = (tenantId != null && !tenantId.equals(TenantContext.DEFAULT_TENANT))
                    ? eventoRepository.findByTenantId(tenantId).orElse(null)
                    : null;
            if (evento != null) {
                asignados.forEach(p -> participantStateContextService.recalcularEstado(p, evento));
            }
            participantRepository.saveAll(asignados);
        }

        log.info("Asignación masiva Hoteles completada. Asignados: {}, Sin habitación: {}",
                asignados.size(), noAsignados.size());
        return new AsignacionHabitacionesResultadoDTO(asignados.size(), noAsignados.size(), noAsignados);
    }

    private Map<UUID, Long> obtenerOcupacionPorHotel(UUID hotelId) {
        Map<UUID, Long> ocupacion = new HashMap<>();
        for (ParticipantRepository.HabitacionOcupacionProjection row : participantRepository.countParticipantesPorHabitacionByHotelId(hotelId)) {
            if (row.getHabitacionId() != null && row.getOcupacionActual() != null) {
                ocupacion.put(row.getHabitacionId(), row.getOcupacionActual());
            }
        }
        return ocupacion;
    }

    private boolean cumpleCriteriosDinamicos(ParticipantsEntity p, HabitacionEntity h) {
        return CriteriosDinamicosEvaluator.cumpleCriterios(p.getRespuestasDinamicas(), h.getCriteriosDinamicos());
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
