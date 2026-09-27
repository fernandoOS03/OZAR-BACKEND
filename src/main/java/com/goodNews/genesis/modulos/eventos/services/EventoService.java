package com.goodNews.genesis.modulos.eventos.services;

import com.goodNews.genesis.core.exceptions.BadRequestException;
import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.core.multitenancy.TenantContext;
import com.goodNews.genesis.core.multitenancy.TenantMigrationService;
import com.goodNews.genesis.modulos.eventos.dtos.EventoRequestDTO;
import com.goodNews.genesis.modulos.eventos.dtos.EventoResponseDTO;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.formularios.entities.FormularioCampoEntity;
import com.goodNews.genesis.modulos.formularios.enums.TipoCampoEnum;
import com.goodNews.genesis.modulos.formularios.repositories.FormularioCampoRepository;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.modulos.reportes.dtos.DashboardResumen;
import com.goodNews.genesis.modulos.reportes.services.ReportesService;
import com.goodNews.genesis.shared.enums.EstadoGrupoEnum;
import com.goodNews.genesis.shared.enums.EstadoHospedajeEnum;
import com.goodNews.genesis.shared.enums.EstadoPagoEnum;
import com.goodNews.genesis.shared.enums.EstadoTransporteEnum;
import com.goodNews.genesis.shared.enums.ModuloEnum;
import com.goodNews.genesis.shared.enums.ModuloEstadoRegistry;
import com.goodNews.genesis.shared.services.EstadoGeneralService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;

import com.goodNews.genesis.core.multitenancy.TenantRunner;

@Slf4j
@Service
@RequiredArgsConstructor
public class EventoService {

    private final EventoRepository eventoRepository;
    private final TenantMigrationService tenantMigrationService;
    private final FormularioCampoRepository formularioCampoRepository;
    private final ParticipantRepository participantRepository;
    private final EstadoGeneralService estadoGeneralService;
    private final ReportesService reportesService;
    private final DataSource dataSource;
    private final TenantRunner tenantRunner;

	// ── findByActivoTrue() vs findAll(): evita cargar eventos eliminados (activo=false)
	// y permite que PostgreSQL use el índice parcial sobre la columna activo.
	// EventoService no tiene @Transactional de clase, por lo que aquí sí es seguro
	// aplicar readOnly=true a nivel de método sin conflicto con el multitenancy. ──
	@Transactional(readOnly = true)
    public List<EventoResponseDTO> obtenerTodosLosEventos() {
        return eventoRepository.findByActivoTrue().stream()
                .map(e -> mapToDTO(e, true))
                .collect(Collectors.toList());
    }

    public EventoResponseDTO obtenerEventoPorId(UUID id) {
        EventoEntity evento = eventoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + id));
        if (!evento.isActivo()) {
            throw new ResourceNotFoundException("Evento no encontrado con ID: " + id);
        }
        return mapToDTO(evento);
    }

    public EventoResponseDTO obtenerEventoPorIdBasico(UUID id) {
        EventoEntity evento = eventoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + id));
        if (!evento.isActivo()) {
            throw new ResourceNotFoundException("Evento no encontrado con ID: " + id);
        }
        return mapToDTO(evento, true);
    }

    public EventoResponseDTO crearEvento(EventoRequestDTO requestDTO) {
        if (eventoRepository.existsBySlug(requestDTO.getSlug())) {
            throw new BadRequestException("El slug '" + requestDTO.getSlug() + "' ya está en uso.");
        }

        validarFechas(requestDTO.getFechaInicio(), requestDTO.getFechaFin());

        String tenantId = slugToTenantId(requestDTO.getSlug());

        EventoEntity entidad = new EventoEntity();
        entidad.setNombre(requestDTO.getNombre());
        entidad.setDescripcion(requestDTO.getDescripcion());
        entidad.setSlug(requestDTO.getSlug());
        entidad.setFechaInicio(requestDTO.getFechaInicio());
        entidad.setFechaFin(requestDTO.getFechaFin());
        entidad.setRequierePagos(requestDTO.isRequierePagos());
        entidad.setRequiereGrupos(requestDTO.isRequiereGrupos());
        entidad.setRequiereHoteles(requestDTO.isRequiereHoteles());
        entidad.setRequiereViajes(requestDTO.isRequiereViajes());
        entidad.setRequiereBoletos(requestDTO.isRequiereBoletos());
        entidad.setRequiereCorreos(requestDTO.isRequiereCorreos());
        entidad.setTenantId(tenantId);

        EventoEntity eventoGuardado = eventoRepository.saveAndFlush(entidad);
        log.info("Evento '{}' creado con slug '{}' y tenantId '{}'",
                eventoGuardado.getNombre(), eventoGuardado.getSlug(), tenantId);

        try {
            tenantMigrationService.initDatabaseForTenant(tenantId);
            log.info("Schema '{}' provisionado exitosamente para el evento '{}'", tenantId, eventoGuardado.getNombre());
        } catch (Exception e) {
            log.error("Error al provisionar el schema del tenant '{}': {}", tenantId, e.getMessage(), e);
            eventoRepository.delete(eventoGuardado);
            throw new BadRequestException("No se pudo crear el esquema para el evento: " + e.getMessage());
        }

        return mapToDTO(eventoGuardado, true);
    }

    @Transactional
    public EventoResponseDTO editarEvento(UUID id, EventoRequestDTO requestDTO) {
        EventoEntity entidad = eventoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + id));

        validarFechas(requestDTO.getFechaInicio(), requestDTO.getFechaFin());

        boolean pagosAnterior = entidad.isRequierePagos();
        boolean gruposAnterior = entidad.isRequiereGrupos();
        boolean hotelesAnterior = entidad.isRequiereHoteles();
        boolean viajesAnterior = entidad.isRequiereViajes();

        entidad.setNombre(requestDTO.getNombre());
        entidad.setDescripcion(requestDTO.getDescripcion());
        entidad.setFechaInicio(requestDTO.getFechaInicio());
        entidad.setFechaFin(requestDTO.getFechaFin());
        entidad.setRequierePagos(requestDTO.isRequierePagos());
        entidad.setRequiereGrupos(requestDTO.isRequiereGrupos());
        entidad.setRequiereHoteles(requestDTO.isRequiereHoteles());
        entidad.setRequiereViajes(requestDTO.isRequiereViajes());
        entidad.setRequiereBoletos(requestDTO.isRequiereBoletos());
        entidad.setRequiereCorreos(requestDTO.isRequiereCorreos());

        EventoEntity actualizado = eventoRepository.save(entidad);
        log.info("Evento '{}' actualizado", actualizado.getNombre());

        boolean huboCambios = pagosAnterior != requestDTO.isRequierePagos()
                || gruposAnterior != requestDTO.isRequiereGrupos()
                || hotelesAnterior != requestDTO.isRequiereHoteles()
                || viajesAnterior != requestDTO.isRequiereViajes();
        if (huboCambios) {
            recalcularEstadosParticipantes(actualizado,
                    pagosAnterior, gruposAnterior, hotelesAnterior, viajesAnterior);
        }

        return mapToDTO(actualizado);
    }

    private void recalcularEstadosParticipantes(EventoEntity evento,
            boolean pagosAnterior, boolean gruposAnterior,
            boolean hotelesAnterior, boolean viajesAnterior) {
        tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
            List<ParticipantsEntity> participantes = participantRepository.findAll();
            if (participantes.isEmpty()) {
                log.info("Evento '{}': sin participantes, no se recalculan estados", evento.getNombre());
                return;
            }

            int afectados = 0;
            for (ParticipantsEntity p : participantes) {
                boolean modificado = false;

                if (pagosAnterior && !evento.isRequierePagos()) {
                    p.setEstadoPago(EstadoPagoEnum.NO_APLICA);
                    modificado = true;
                } else if (!pagosAnterior && evento.isRequierePagos()
                        && p.getEstadoPago() == EstadoPagoEnum.NO_APLICA) {
                    p.setEstadoPago(EstadoPagoEnum.PENDIENTE);
                    modificado = true;
                }

                if (viajesAnterior && !evento.isRequiereViajes()) {
                    p.setEstadoTransporte(EstadoTransporteEnum.NO_APLICA);
                    modificado = true;
                } else if (!viajesAnterior && evento.isRequiereViajes()
                        && p.getEstadoTransporte() == EstadoTransporteEnum.NO_APLICA) {
                    p.setEstadoTransporte(EstadoTransporteEnum.PENDIENTE);
                    modificado = true;
                }

                if (gruposAnterior && !evento.isRequiereGrupos()) {
                    p.setEstadoGrupo(EstadoGrupoEnum.NO_APLICA);
                    modificado = true;
                } else if (!gruposAnterior && evento.isRequiereGrupos()
                        && p.getEstadoGrupo() == EstadoGrupoEnum.NO_APLICA) {
                    p.setEstadoGrupo(EstadoGrupoEnum.PENDIENTE);
                    modificado = true;
                }

                if (hotelesAnterior && !evento.isRequiereHoteles()) {
                    p.setEstadoHospedaje(EstadoHospedajeEnum.NO_APLICA);
                    modificado = true;
                } else if (!hotelesAnterior && evento.isRequiereHoteles()
                        && p.getEstadoHospedaje() == EstadoHospedajeEnum.NO_APLICA) {
                    p.setEstadoHospedaje(EstadoHospedajeEnum.PENDIENTE);
                    modificado = true;
                }

                if (modificado) {
                    estadoGeneralService.recalcular(p, evento);
                    afectados++;
                }
            }

            if (afectados > 0) {
                participantRepository.saveAll(participantes);
            }
            log.info("Evento '{}': estados recalculados para {} participantes", evento.getNombre(), afectados);
        });
    }

    @Transactional
    public void eliminarEvento(UUID id) {
        EventoEntity entidad = eventoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + id));

        entidad.setActivo(false);
        eventoRepository.save(entidad);
        log.info("Evento '{}' eliminado lógicamente (activo=false)", entidad.getNombre());
    }

    private String slugToTenantId(String slug) {
        return "evt_" + slug.toLowerCase()
                .replaceAll("[^a-z0-9_]", "_")
                .replaceAll("_+", "_")
                .replaceAll("^_|_$", "");
    }

    private void validarFechas(LocalDate fechaInicio, LocalDate fechaFin) {
        if (fechaFin.isBefore(fechaInicio)) {
            throw new BadRequestException("La fecha de fin no puede ser anterior a la fecha de inicio.");
        }
    }

    private void dropTenantSchema(String tenantId) {
        try (Connection conn = dataSource.getConnection();
                Statement stmt = conn.createStatement()) {
            String safeTenantId = tenantId.replaceAll("[^a-zA-Z0-9_]", "");
            stmt.execute("DROP SCHEMA IF EXISTS \"" + safeTenantId + "\" CASCADE");
        } catch (Exception e) {
            log.error("Error al eliminar schema '{}': {}", tenantId, e.getMessage(), e);
            throw new RuntimeException("Error al eliminar el schema del evento: " + tenantId, e);
        }
    }

    private FormularioCampoEntity crearCampoEsencial(String llave, String etiqueta, TipoCampoEnum tipo,
            boolean requerido, List<String> opciones, int orden,
            JsonNode reglasValidacion) {
        FormularioCampoEntity campo = new FormularioCampoEntity();
        campo.setLlave(llave);
        campo.setEtiqueta(etiqueta);
        campo.setTipo(tipo);
        campo.setRequerido(requerido);
        campo.setOpciones(opciones != null ? opciones : List.of());
        campo.setOrden(orden);
        campo.setEsEsencial(true);
        campo.setReglasValidacion(reglasValidacion);
        return campo;
    }

    private static JsonNode dataSource(String nombre) {
        return JsonNodeFactory.instance.objectNode().put("dataSource", nombre);
    }

    private EventoResponseDTO mapToDTO(EventoEntity entidad) {
        return mapToDTO(entidad, false);
    }

    private EventoResponseDTO mapToDTO(EventoEntity entidad, boolean esNuevo) {
        EventoResponseDTO dto = new EventoResponseDTO();
        dto.setId(entidad.getId());
        dto.setNombre(entidad.getNombre());
        dto.setDescripcion(entidad.getDescripcion());
        dto.setSlug(entidad.getSlug());
        dto.setFechaInicio(entidad.getFechaInicio());
        dto.setFechaFin(entidad.getFechaFin());
        dto.setRequierePagos(entidad.isRequierePagos());
        dto.setRequiereGrupos(entidad.isRequiereGrupos());
        dto.setRequiereHoteles(entidad.isRequiereHoteles());
        dto.setRequiereViajes(entidad.isRequiereViajes());
        dto.setRequiereBoletos(entidad.isRequiereBoletos());
        dto.setRequiereCorreos(entidad.isRequiereCorreos());
        dto.setTenantId(entidad.getTenantId());

        LocalDate now = LocalDate.now();
        if (!entidad.isActivo()) {
            dto.setStatus("Inactivo");
        } else if (entidad.getFechaInicio() != null && now.isBefore(entidad.getFechaInicio())) {
            dto.setStatus("Borrador");
        } else if (entidad.getFechaFin() != null && now.isAfter(entidad.getFechaFin())) {
            dto.setStatus("Finalizado");
        } else {
            dto.setStatus("Activo");
        }

        if (esNuevo) {
            dto.setParticipantsCount(0);
            dto.setRevenue("$0.00");
        } else {
            completarMetricas(dto, entidad);
        }

        Map<String, List<String>> modulos = new LinkedHashMap<>();
        if (entidad.isRequierePagos()) {
            modulos.put("pagos", ModuloEstadoRegistry.estadosDe(ModuloEnum.PAGOS));
        }
        if (entidad.isRequiereGrupos()) {
            modulos.put("grupos", ModuloEstadoRegistry.estadosDe(ModuloEnum.GRUPOS));
        }
        if (entidad.isRequiereHoteles()) {
            modulos.put("hospedaje", ModuloEstadoRegistry.estadosDe(ModuloEnum.HOSPEDAJE));
        }
        if (entidad.isRequiereViajes()) {
            modulos.put("viajes", ModuloEstadoRegistry.estadosDe(ModuloEnum.VIAJES));
        }
        if (entidad.isRequiereBoletos()) {
            modulos.put("boletos", ModuloEstadoRegistry.estadosDe(ModuloEnum.BOLETOS));
        }
        if (entidad.isRequiereCorreos()) {
            modulos.put("correos", ModuloEstadoRegistry.estadosDe(ModuloEnum.CORREOS));
        }
        dto.setModulosHabilitados(modulos);

        return dto;
    }

    private void completarMetricas(EventoResponseDTO dto, EventoEntity evento) {
        try {
            if (evento.getTenantId() == null || evento.getTenantId().isBlank()) {
                dto.setParticipantsCount(0);
                dto.setRevenue("$0.00");
                return;
            }
            DashboardResumen resumen = reportesService.obtenerResumen(evento.getId());
            if (resumen != null) {
                dto.setParticipantsCount(resumen.totalInscripciones());
                dto.setRevenue(String.format(Locale.US, "$%,.2f", resumen.ingresos()));
            } else {
                dto.setParticipantsCount(0);
                dto.setRevenue("$0.00");
            }
        } catch (Exception e) {
            log.warn("Error al completar métricas para el evento '{}' (ID: {}): {}", evento.getNombre(), evento.getId(), e.getMessage());
            dto.setParticipantsCount(0);
            dto.setRevenue("$0.00");
        }
    }

    public EventoResponseDTO obtenerEventoPorSlug(String slug) {
        EventoEntity evento = eventoRepository.findBySlug(slug)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con slug: " + slug));
        if (!evento.isActivo()) {
            throw new ResourceNotFoundException("Evento no encontrado con slug: " + slug);
        }
        return mapToDTO(evento, true);
    }
}
