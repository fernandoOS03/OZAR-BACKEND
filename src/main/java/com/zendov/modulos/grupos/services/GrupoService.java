package com.zendov.modulos.grupos.services;

import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.exceptions.UnprocessableEntityException;
import com.zendov.modulos.grupos.dtos.AsignacionResultadoDTO;
import com.zendov.modulos.grupos.dtos.GrupoRequestDTO;
import com.zendov.modulos.grupos.dtos.GrupoResponseDTO;
import com.zendov.modulos.grupos.entities.GrupoEntity;
import com.zendov.modulos.grupos.repositories.GrupoRepository;
import com.zendov.modulos.grupos.repositories.GrupoRepository.GrupoAlumnosCountProjection;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.EstadoGrupoEnum;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.shared.utils.CriteriosDinamicosEvaluator;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.core.multitenancy.TenantContext;

import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class GrupoService {

    private final GrupoRepository grupoRepository;
    private final ParticipantRepository participantRepository;
    private final ParticipantStateContextService participantStateContextService;
    private final EventoRepository eventoRepository;
    private final JdbcTemplate jdbcTemplate;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.zendov.core.security.guards.TenantOwnershipGuard tenantOwnershipGuard;

    private void assertOwnership() {
        String currentTenant = TenantContext.getCurrentTenant();
        if (tenantOwnershipGuard != null && currentTenant != null && !TenantContext.DEFAULT_TENANT.equalsIgnoreCase(currentTenant)) {
            tenantOwnershipGuard.assertCurrentUserOwnsTenant(currentTenant);
        }
    }

    private void adquirirLockAsignacionGrupos() {
        if (jdbcTemplate != null) {
            jdbcTemplate.execute("SELECT pg_advisory_xact_lock(hashtext(COALESCE(current_schema(), 'public') || ':asignacion_grupos'))");
        }
    }

    public GrupoResponseDTO crearGrupo(GrupoRequestDTO dto) {
        assertOwnership();
        if (dto.nombre() == null || dto.nombre().isBlank()) {
            throw new BadRequestException("El nombre del grupo es obligatorio");
        }
        String genero = normalizarGenero(dto.genero());
        int edadMinima = dto.edadMinima() != null ? dto.edadMinima() : 0;
        int edadMaxima = dto.edadMaxima() != null ? dto.edadMaxima() : 99;
        validarRangoEdad(edadMinima, edadMaxima);

        adquirirLockAsignacionGrupos();

        ParticipantsEntity maestro = null;
        if (dto.maestroId() != null) {
            maestro = obtenerMaestroValidado(dto.maestroId(), genero);
        }

        GrupoEntity grupo = new GrupoEntity();
        grupo.setNombre(dto.nombre().trim());
        grupo.setGenero(genero);
        grupo.setEdadMinima(edadMinima);
        grupo.setEdadMaxima(edadMaxima);
        grupo.setCapacidadMax(dto.capacidadMax() != null ? dto.capacidadMax() : 5);
        grupo.setCriteriosDinamicos(dto.criteriosDinamicos() != null ? dto.criteriosDinamicos() : new HashMap<>());
        grupo.setMaestro(maestro);

        GrupoEntity guardado = grupoRepository.save(grupo);

        if (maestro != null) {
            maestro.setGrupo(guardado);
            maestro.setEstadoGrupo(EstadoGrupoEnum.ASIGNADO);
            recalcularEstadosParticipantes(List.of(maestro));
            participantRepository.save(maestro);
            log.info("Grupo '{}' creado con maestro '{}'", guardado.getNombre(), maestro.getNombres());
        } else {
            log.info("Grupo '{}' creado sin maestro", guardado.getNombre());
        }

        return new GrupoResponseDTO(guardado);
    }

    @Transactional(readOnly = true)
    public List<GrupoResponseDTO> listarGrupos() {
        assertOwnership();
        return grupoRepository.findAllForListing()
                .stream()
                .map(GrupoResponseDTO::new)
                .toList();
    }

    @Transactional(readOnly = true)
    public GrupoResponseDTO obtenerGrupoPorId(UUID id) {
        assertOwnership();
        GrupoEntity grupo = encontrarGrupo(id);

        List<ParticipantsEntity> alumnos = obtenerAlumnos(grupo);

        return new GrupoResponseDTO(grupo, alumnos);
    }

    public GrupoResponseDTO editarGrupo(UUID id, GrupoRequestDTO dto) {
        assertOwnership();
        adquirirLockAsignacionGrupos();
        GrupoEntity grupo = grupoRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Grupo no encontrado: " + id));

        int edadMinima = dto.edadMinima() != null ? dto.edadMinima() : grupo.getEdadMinima();
        int edadMaxima = dto.edadMaxima() != null ? dto.edadMaxima() : grupo.getEdadMaxima();
        validarRangoEdad(edadMinima, edadMaxima);

        String nuevoGenero = dto.genero() != null ? normalizarGenero(dto.genero()) : grupo.getGenero();
        ParticipantsEntity maestroActual = grupo.getMaestro();

        UUID nuevoMaestroId = dto.maestroId();
        boolean cambioMaestro = (maestroActual == null && nuevoMaestroId != null) ||
                (maestroActual != null && !maestroActual.getId().equals(nuevoMaestroId));

        if (cambioMaestro) {
            if (maestroActual != null) {
                maestroActual.setGrupo(null);
                maestroActual.setEstadoGrupo(EstadoGrupoEnum.PENDIENTE);
                recalcularEstadosParticipantes(List.of(maestroActual));
                participantRepository.save(maestroActual);
                grupo.setMaestro(null);
            }

            if (nuevoMaestroId != null) {
                ParticipantsEntity nuevoMaestro = obtenerMaestroValidado(nuevoMaestroId, nuevoGenero);
                nuevoMaestro.setGrupo(grupo);
                nuevoMaestro.setEstadoGrupo(EstadoGrupoEnum.ASIGNADO);
                recalcularEstadosParticipantes(List.of(nuevoMaestro));
                participantRepository.save(nuevoMaestro);
                grupo.setMaestro(nuevoMaestro);
            }
        } else if (maestroActual != null) {
            validarGeneroMaestro(maestroActual, nuevoGenero);
        }

        if (dto.nombre() != null && !dto.nombre().isBlank()) {
            grupo.setNombre(dto.nombre().trim());
        }
        grupo.setGenero(nuevoGenero);
        grupo.setEdadMinima(edadMinima);
        grupo.setEdadMaxima(edadMaxima);
        if (dto.capacidadMax() != null) {
            long alumnosActuales = contarAlumnos(grupo);
            if (dto.capacidadMax() < alumnosActuales) {
                throw new BadRequestException(
                        "No puedes reducir la capacidad máxima a " + dto.capacidadMax()
                                + " porque el grupo tiene actualmente " + alumnosActuales + " alumnos asignados.");
            }
            grupo.setCapacidadMax(dto.capacidadMax());
        }
        if (dto.criteriosDinamicos() != null) {
            grupo.setCriteriosDinamicos(dto.criteriosDinamicos());
        }

        GrupoEntity actualizado = grupoRepository.save(grupo);
        return new GrupoResponseDTO(actualizado);
    }

    public void eliminarGrupo(UUID id) {
        assertOwnership();
        adquirirLockAsignacionGrupos();
        GrupoEntity grupo = encontrarGrupo(id);

        List<ParticipantsEntity> todos = participantRepository.findByGrupoId(id);
        todos.forEach(p -> {
            p.setGrupo(null);
            p.setEstadoGrupo(EstadoGrupoEnum.PENDIENTE);
        });

        recalcularEstadosParticipantes(todos);
        if (!todos.isEmpty()) {
            participantRepository.saveAll(todos);
        }

        grupoRepository.delete(grupo);
        log.info("Grupo '{}' eliminado. {} participantes desasignados.", grupo.getNombre(), todos.size());
    }

    public void removerParticipanteDeGrupo(UUID grupoId, UUID participanteId) {
        assertOwnership();
        GrupoEntity grupo = encontrarGrupo(grupoId);

        if (grupo.getMaestro() != null && grupo.getMaestro().getId().equals(participanteId)) {
            throw new BadRequestException(
                    "No puedes remover al maestro del grupo. " +
                            "Para cambiar al maestro, edita el grupo.");
        }

        ParticipantsEntity participante = participantRepository.findById(participanteId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Participante no encontrado: " + participanteId));

        if (participante.getGrupo() == null || !participante.getGrupo().getId().equals(grupoId)) {
            throw new BadRequestException(
                    "El participante no pertenece a este grupo.");
        }

        participante.setGrupo(null);
        participante.setEstadoGrupo(EstadoGrupoEnum.PENDIENTE);
        recalcularEstadosParticipantes(List.of(participante));
        participantRepository.save(participante);
        log.info("Participante '{}' removido del grupo '{}'", participanteId, grupo.getNombre());
    }

    public GrupoResponseDTO reasignarParticipante(UUID participanteId, UUID nuevoGrupoId) {
        assertOwnership();
        adquirirLockAsignacionGrupos();
        ParticipantsEntity participante = participantRepository.findById(participanteId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Participante no encontrado: " + participanteId));

        validarEstadoConfirmado(participante, "alumno");

        GrupoEntity nuevoGrupo = grupoRepository.findByIdForUpdate(nuevoGrupoId)
                .orElseThrow(() -> new ResourceNotFoundException("Grupo no encontrado: " + nuevoGrupoId));

        grupoRepository.findByMaestroId(participanteId).ifPresent(g -> {
            if (g.getId().equals(nuevoGrupoId)) {
                throw new BadRequestException(
                        "El participante ya es maestro del grupo '" + g.getNombre() + "'.");
            }
            throw new BadRequestException(
                    "El participante es maestro del grupo '" + g.getNombre() +
                            "'. Para reasignarlo debes primero cambiar el maestro de ese grupo.");
        });

        if (participante.getGrupo() != null && participante.getGrupo().getId().equals(nuevoGrupoId)) {
            throw new BadRequestException(
                    "El participante ya pertenece al grupo '" + nuevoGrupo.getNombre() + "'.");
        }

        // 1. Validar cupo
        if (contarAlumnos(nuevoGrupo) >= nuevoGrupo.getCapacidadMax()) {
            throw new UnprocessableEntityException(
                    "El grupo '" + nuevoGrupo.getNombre() + "' ya alcanzó su capacidad máxima (" +
                            nuevoGrupo.getCapacidadMax() + " alumnos).");
        }

        // 2. Validar género
        if (!"MIXTO".equalsIgnoreCase(nuevoGrupo.getGenero())
                && (participante.getGenero() == null
                        || !nuevoGrupo.getGenero().equalsIgnoreCase(participante.getGenero().trim()))) {
            throw new UnprocessableEntityException(
                    "El género del participante ("
                            + (participante.getGenero() != null ? participante.getGenero() : "no definido") +
                            ") no coincide con el del grupo (" + nuevoGrupo.getGenero() + ").");
        }

        // 3. Validar rango de edad
        if (tieneFiltroEdad(nuevoGrupo)) {
            LocalDate fechaNac = participante.getFechaNacimiento();
            if (fechaNac == null) {
                throw new UnprocessableEntityException(
                        "El participante no tiene fecha de nacimiento registrada y el grupo '"
                                + nuevoGrupo.getNombre() + "' requiere un rango de edad ("
                                + (nuevoGrupo.getEdadMinima() != null ? nuevoGrupo.getEdadMinima() : 0)
                                + "-" + (nuevoGrupo.getEdadMaxima() != null ? nuevoGrupo.getEdadMaxima() : 99)
                                + " años).");
            }
            int edad = calcularEdad(fechaNac);
            if (nuevoGrupo.getEdadMinima() != null && edad < nuevoGrupo.getEdadMinima()) {
                throw new UnprocessableEntityException(
                        "La edad del participante (" + edad + " años) es menor a la edad mínima requerida (" +
                                nuevoGrupo.getEdadMinima() + " años) para el grupo '" + nuevoGrupo.getNombre() + "'.");
            }
            if (nuevoGrupo.getEdadMaxima() != null && edad > nuevoGrupo.getEdadMaxima()) {
                throw new UnprocessableEntityException(
                        "La edad del participante (" + edad + " años) supera la edad máxima permitida (" +
                                nuevoGrupo.getEdadMaxima() + " años) para el grupo '" + nuevoGrupo.getNombre() + "'.");
            }
        }

        // 4. Validar criterios dinámicos
        if (!participanteCumpleCriteriosDinamicos(participante, nuevoGrupo)) {
            throw new UnprocessableEntityException(
                    "El participante no cumple con los criterios dinámicos configurados para el grupo '"
                            + nuevoGrupo.getNombre() + "'.");
        }

        participante.setGrupo(nuevoGrupo);
        participante.setEstadoGrupo(EstadoGrupoEnum.ASIGNADO);
        recalcularEstadosParticipantes(List.of(participante));
        participantRepository.save(participante);

        List<ParticipantsEntity> alumnosActualizados = obtenerAlumnos(nuevoGrupo);
        return new GrupoResponseDTO(nuevoGrupo, alumnosActualizados);
    }

    public AsignacionResultadoDTO asignarGruposMasivo() {
        assertOwnership();
        adquirirLockAsignacionGrupos();
        List<ParticipantsEntity> sinGrupo = participantRepository.findByGrupoIsNullAndEstadoGeneralIn(
                List.of(EstadoGeneralEnum.CONFIRMADO, EstadoGeneralEnum.COMPLETADO));
        log.info("Iniciando asignación masiva. Participantes sin grupo: {}", sinGrupo.size());

        List<ParticipantsEntity> asignados = new ArrayList<>();
        List<UUID> noAsignados = new ArrayList<>();

        List<GrupoEntity> todosLosGrupos = grupoRepository.findAll();

        Map<UUID, Long> alumnosPorGrupo = new HashMap<>();
        for (GrupoAlumnosCountProjection countRow : grupoRepository.countAlumnosPorGrupo()) {
            alumnosPorGrupo.put(countRow.getGrupoId(),
                    countRow.getAlumnosActuales() != null ? countRow.getAlumnosActuales() : 0L);
        }

        for (ParticipantsEntity participante : sinGrupo) {
            if (participante.getEstadoGeneral() != EstadoGeneralEnum.CONFIRMADO
                    && participante.getEstadoGeneral() != EstadoGeneralEnum.COMPLETADO) {
                noAsignados.add(participante.getId());
                log.debug("Saltando participante {} — estado: {}",
                        participante.getId(), participante.getEstadoGeneral());
                continue;
            }

            LocalDate fechaNac = participante.getFechaNacimiento();
            Integer edad = fechaNac != null ? calcularEdad(fechaNac) : null;

            Optional<GrupoEntity> grupoElegidoOpt = todosLosGrupos.stream()
                    .filter(g -> {
                        if (g.getGenero() != null && !"MIXTO".equalsIgnoreCase(g.getGenero())) {
                            String generoParticipante = participante.getGenero();
                            if (generoParticipante == null
                                    || !g.getGenero().equalsIgnoreCase(generoParticipante.trim())) {
                                return false;
                            }
                        }
                        if (tieneFiltroEdad(g)) {
                            if (edad == null) {
                                return false;
                            }
                            if ((g.getEdadMinima() != null && edad < g.getEdadMinima())
                                    || (g.getEdadMaxima() != null && edad > g.getEdadMaxima())) {
                                return false;
                            }
                        }
                        long alumnos = alumnosPorGrupo.getOrDefault(g.getId(), 0L);
                        if (alumnos >= g.getCapacidadMax()) {
                            return false;
                        }
                        return participanteCumpleCriteriosDinamicos(participante, g);
                    })
                    .max(Comparator.comparingLong(g -> alumnosPorGrupo.getOrDefault(g.getId(), 0L)));

            if (grupoElegidoOpt.isEmpty()) {
                noAsignados.add(participante.getId());
                log.debug("Sin grupo para participante {} (género={}, edad={})",
                        participante.getId(), participante.getGenero(), edad);
            } else {
                GrupoEntity grupoElegido = grupoElegidoOpt.get();
                participante.setGrupo(grupoElegido);
                participante.setEstadoGrupo(EstadoGrupoEnum.ASIGNADO);
                asignados.add(participante);
                alumnosPorGrupo.merge(grupoElegido.getId(), 1L, Long::sum);
            }
        }

        if (!asignados.isEmpty()) {
            recalcularEstadosParticipantes(asignados);
            participantRepository.saveAll(asignados);
        }

        log.info("Asignación masiva completada. Asignados: {}, Sin grupo: {}",
                asignados.size(), noAsignados.size());

        return new AsignacionResultadoDTO(asignados.size(), noAsignados.size(), noAsignados);
    }

    private boolean participanteCumpleCriteriosDinamicos(ParticipantsEntity p, GrupoEntity g) {
        return CriteriosDinamicosEvaluator.cumpleCriterios(p.getRespuestasDinamicas(), g.getCriteriosDinamicos());
    }

    private GrupoEntity encontrarGrupo(UUID id) {
        return grupoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Grupo no encontrado: " + id));
    }

    private ParticipantsEntity obtenerMaestroValidado(UUID maestroId, String generoGrupo) {
        ParticipantsEntity maestro = participantRepository.findById(maestroId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "El participante seleccionado como maestro no existe: " + maestroId));

        validarEstadoConfirmado(maestro, "maestro");
        validarGeneroMaestro(maestro, generoGrupo);

        grupoRepository.findByMaestroId(maestroId).ifPresent(g -> {
            throw new BadRequestException(
                    "El participante ya es maestro del grupo '" + g.getNombre() +
                            "'. Un participante solo puede liderar un grupo a la vez.");
        });

        return maestro;
    }

    private void validarGeneroMaestro(ParticipantsEntity maestro, String generoGrupo) {
        if (!"MIXTO".equalsIgnoreCase(generoGrupo)
                && (maestro.getGenero() == null || !maestro.getGenero().trim().equalsIgnoreCase(generoGrupo))) {
            throw new BadRequestException(
                    "El maestro debe ser del mismo género que el grupo (o grupo Mixto). " +
                            "Género del grupo: " + generoGrupo +
                            ", Género del maestro: "
                            + (maestro.getGenero() != null ? maestro.getGenero() : "no definido"));
        }
    }

    private boolean tieneFiltroEdad(GrupoEntity grupo) {
        return (grupo.getEdadMinima() != null && grupo.getEdadMinima() > 0)
                || (grupo.getEdadMaxima() != null && grupo.getEdadMaxima() < 99);
    }

    private long contarAlumnos(GrupoEntity grupo) {
        UUID maestroId = grupo.getMaestro() != null ? grupo.getMaestro().getId() : null;
        return maestroId != null
                ? participantRepository.countByGrupoIdAndIdNot(grupo.getId(), maestroId)
                : participantRepository.countByGrupoId(grupo.getId());
    }

    private void validarEstadoConfirmado(ParticipantsEntity participante, String rol) {
        if (participante.getEstadoGeneral() != EstadoGeneralEnum.CONFIRMADO
                && participante.getEstadoGeneral() != EstadoGeneralEnum.COMPLETADO) {
            throw new BadRequestException(
                    "El participante '" + participante.getNombres() + " " + participante.getApellidos() +
                            "' no puede ser asignado como " + rol + " porque su estado general es '" +
                            participante.getEstadoGeneral() + "'. Solo se permiten participantes CONFIRMADOS o COMPLETADOS.");
        }
    }

    private void validarRangoEdad(Integer edadMinima, Integer edadMaxima) {
        if (edadMinima >= edadMaxima) {
            throw new BadRequestException(
                    "La edad mínima (" + edadMinima + ") debe ser menor que la edad máxima (" + edadMaxima + ").");
        }
    }

    private String normalizarGenero(String genero) {
        if (genero == null || genero.isBlank()) {
            return "MIXTO";
        }
        String normalizado = genero.trim().toUpperCase();
        if (!"MASCULINO".equals(normalizado) && !"FEMENINO".equals(normalizado) && !"MIXTO".equals(normalizado)) {
            throw new BadRequestException("El género del grupo debe ser MASCULINO, FEMENINO o MIXTO.");
        }
        return normalizado;
    }

    private List<ParticipantsEntity> obtenerAlumnos(GrupoEntity grupo) {
        List<ParticipantsEntity> todos = participantRepository.findByGrupoId(grupo.getId());
        UUID maestroId = grupo.getMaestro() != null ? grupo.getMaestro().getId() : null;
        return todos.stream()
                .filter(p -> maestroId == null || !p.getId().equals(maestroId))
                .toList();
    }

    private void recalcularEstadosParticipantes(List<ParticipantsEntity> participantes) {
        if (participantes == null || participantes.isEmpty()) {
            return;
        }
        String tenantId = TenantContext.getCurrentTenant();
        EventoEntity evento = (tenantId != null && !TenantContext.DEFAULT_TENANT.equalsIgnoreCase(tenantId))
                ? eventoRepository.findByTenantId(tenantId).orElse(null)
                : null;
        if (evento != null) {
            participantes.forEach(p -> participantStateContextService.recalcularEstado(p, evento));
        }
    }

    private int calcularEdad(LocalDate fechaNacimiento) {
        return Period.between(fechaNacimiento, LocalDate.now()).getYears();
    }
}
