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
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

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

    // ==========================================================
    // GET: Listar todos los eventos
    // ==========================================================
    public List<EventoResponseDTO> obtenerTodosLosEventos() {
        return eventoRepository.findAll().stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }

    // ==========================================================
    // GET: Obtener evento por ID
    // ==========================================================
    public EventoResponseDTO obtenerEventoPorId(UUID id) {
        EventoEntity evento = eventoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + id));
        if (!evento.isActivo()) {
            throw new ResourceNotFoundException("Evento no encontrado con ID: " + id);
        }
        return mapToDTO(evento);
    }

    // ==========================================================
    // POST: Crear evento + provisionar tenant
    // ==========================================================
    @Transactional
    public EventoResponseDTO crearEvento(EventoRequestDTO requestDTO) {
        // Validar slug único
        if (eventoRepository.existsBySlug(requestDTO.getSlug())) {
            throw new BadRequestException("El slug '" + requestDTO.getSlug() + "' ya está en uso.");
        }

        // Validar fechas
        validarFechas(requestDTO.getFechaInicio(), requestDTO.getFechaFin());

        // Derivar tenantId del slug
        String tenantId = slugToTenantId(requestDTO.getSlug());

        // Crear entidad del evento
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

        EventoEntity eventoGuardado = eventoRepository.save(entidad);
        log.info("Evento '{}' creado con slug '{}' y tenantId '{}'", 
                eventoGuardado.getNombre(), eventoGuardado.getSlug(), tenantId);

        // Provisionar schema del tenant (crea schema + ejecuta migraciones Flyway)
        tenantMigrationService.initDatabaseForTenant(tenantId);
        log.info("Schema '{}' provisionado exitosamente para el evento '{}'", tenantId, eventoGuardado.getNombre());

        return mapToDTO(eventoGuardado);
    }

    // ==========================================================
    // PUT: Editar evento (no permite cambiar slug/tenantId)
    // ==========================================================
    @Transactional
    public EventoResponseDTO editarEvento(UUID id, EventoRequestDTO requestDTO) {
        EventoEntity entidad = eventoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + id));

        // Validar fechas
        validarFechas(requestDTO.getFechaInicio(), requestDTO.getFechaFin());

        // Capturar flags anteriores para detectar cambios de módulos
        boolean pagosAnterior = entidad.isRequierePagos();
        boolean gruposAnterior = entidad.isRequiereGrupos();
        boolean hotelesAnterior = entidad.isRequiereHoteles();
        boolean viajesAnterior = entidad.isRequiereViajes();

        // El slug y tenantId NO se pueden cambiar (la infra del schema depende de ellos)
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

        // Recalcular en lote el estado de los participantes si cambiaron módulos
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

    /**
     * Recalcula en lote el estado general de todos los participantes del evento
     * cuando cambian los flags de módulos.
     * <ul>
     *   <li>Módulo recién DESHABILITADO → estado del módulo pasa a NO_APLICA.</li>
     *   <li>Módulo recién HABILITADO y participante en NO_APLICA → vuelve a PENDIENTE.</li>
     *   <li>Finalmente se recalcula estadoGeneral con la nueva configuración.</li>
     * </ul>
     */
    private void recalcularEstadosParticipantes(EventoEntity evento,
                                                boolean pagosAnterior, boolean gruposAnterior,
                                                boolean hotelesAnterior, boolean viajesAnterior) {
        String tenantAnterior = TenantContext.getCurrentTenant();
        try {
            TenantContext.setCurrentTenant(evento.getTenantId());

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
        } finally {
            if (tenantAnterior != null) {
                TenantContext.setCurrentTenant(tenantAnterior);
            } else {
                TenantContext.clear();
            }
        }
    }

    // ==========================================================
    // DELETE: Eliminar evento + drop del schema
    // ==========================================================
    @Transactional
    public void eliminarEvento(UUID id) {
        EventoEntity entidad = eventoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + id));

        // Soft delete: cambiar estado activo a falso en lugar de eliminar el schema y registro
        entidad.setActivo(false);
        eventoRepository.save(entidad);
        log.info("Evento '{}' eliminado lógicamente (activo=false)", entidad.getNombre());
    }

    // ==========================================================
    // Helpers privados
    // ==========================================================

    /**
     * Convierte un slug a un tenantId válido para nombre de schema PostgreSQL.
     * Ej: "campamento-2026" → "evt_campamento_2026"
     * Se agrega prefijo "evt_" para evitar colisiones con schemas del sistema.
     */
    private String slugToTenantId(String slug) {
        return "evt_" + slug.toLowerCase()
                .replaceAll("[^a-z0-9_]", "_")  // Reemplazar caracteres no válidos
                .replaceAll("_+", "_")           // Colapsar underscores múltiples
                .replaceAll("^_|_$", "");        // Eliminar underscores al inicio/final
    }

    private void validarFechas(LocalDate fechaInicio, LocalDate fechaFin) {
        if (fechaFin.isBefore(fechaInicio)) {
            throw new BadRequestException("La fecha de fin no puede ser anterior a la fecha de inicio.");
        }
    }

    /**
     * Elimina el schema de un tenant de PostgreSQL.
     * Usa CASCADE para eliminar todas las tablas, secuencias, etc.
     */
    private void dropTenantSchema(String tenantId) {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            // Sanitizar para prevenir SQL injection
            String safeTenantId = tenantId.replaceAll("[^a-zA-Z0-9_]", "");
            stmt.execute("DROP SCHEMA IF EXISTS \"" + safeTenantId + "\" CASCADE");
        } catch (Exception e) {
            log.error("Error al eliminar schema '{}': {}", tenantId, e.getMessage(), e);
            throw new RuntimeException("Error al eliminar el schema del evento: " + tenantId, e);
        }
    }

    /**
     * Inserta los campos esenciales del formulario dinámico en el schema del tenant.
     * Esto se ejecuta después de que Flyway ha creado las tablas.
     */
    private void inicializarCamposEsenciales(String tenantId) {
        // Temporalmente cambiamos el tenant context para operar en el schema correcto
        String tenantAnterior = TenantContext.getCurrentTenant();
        try {
            TenantContext.setCurrentTenant(tenantId);

            List<FormularioCampoEntity> camposEsenciales = List.of(
                crearCampoEsencial("tipoDocumento", "Tipo de Documento", TipoCampoEnum.SELECT, true,
                        List.of("DNI", "CE", "PASAPORTE"), 1, dataSource("TIPOS_DOCUMENTO")),
                crearCampoEsencial("nroDocumento", "Número de Documento", TipoCampoEnum.TEXT, true,
                        null, 2, dataSource("DOCUMENTO")),
                crearCampoEsencial("nombres", "Nombres", TipoCampoEnum.TEXT, true, null, 3, null),
                crearCampoEsencial("apellidos", "Apellidos", TipoCampoEnum.TEXT, true, null, 4, null),
                crearCampoEsencial("email", "Correo Electrónico", TipoCampoEnum.EMAIL, true, null, 5, null),
                crearCampoEsencial("pais", "País", TipoCampoEnum.SELECT, true, List.of(), 6, dataSource("COUNTRIES")),
                crearCampoEsencial("genero", "Género", TipoCampoEnum.SELECT, true,
                        List.of("FEMENINO", "MASCULINO", "PREFIERO_NO_DECIRLO"), 7, null),
                crearCampoEsencial("fechaNacimiento", "Fecha de Nacimiento", TipoCampoEnum.DATE, true, null, 8, null),
                crearCampoEsencial("telefono", "Teléfono", TipoCampoEnum.TEXT, true, null, 9, null)
            );

            formularioCampoRepository.saveAll(camposEsenciales);
        } finally {
            // Restaurar el tenant anterior
            if (tenantAnterior != null) {
                TenantContext.setCurrentTenant(tenantAnterior);
            } else {
                TenantContext.clear();
            }
        }
    }

    private FormularioCampoEntity crearCampoEsencial(String llave, String etiqueta, TipoCampoEnum tipo,
                                                      boolean requerido, List<String> opciones, int orden,
                                                      com.fasterxml.jackson.databind.JsonNode reglasValidacion) {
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

    /** Crea un nodo JSON de marca de catálogo, ej: {"dataSource": "COUNTRIES"} */
    private static com.fasterxml.jackson.databind.JsonNode dataSource(String nombre) {
        return com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode().put("dataSource", nombre);
    }

    private EventoResponseDTO mapToDTO(EventoEntity entidad) {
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
        
        // Calcular estado del evento basado en fechas y estado lógico
        LocalDate now = LocalDate.now();
        if (!entidad.isActivo()) {
            dto.setStatus("Inactivo");
        } else if (now.isBefore(entidad.getFechaInicio())) {
            dto.setStatus("Borrador");
        } else if (now.isAfter(entidad.getFechaFin())) {
            dto.setStatus("Finalizado");
        } else {
            dto.setStatus("Activo");
        }
        
        completarMetricas(dto, entidad);
        // Construir mapa de módulos habilitados con sus estados posibles
        java.util.Map<String, java.util.List<String>> modulos = new java.util.LinkedHashMap<>();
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

    /**
     * Puebla las métricas del Overview (participantes e ingresos) consultando
     * el schema del tenant del evento.
     */
    private void completarMetricas(EventoResponseDTO dto, EventoEntity evento) {
        DashboardResumen resumen = reportesService.obtenerResumen(evento.getId());
        dto.setParticipantsCount(resumen.totalInscripciones());
        dto.setRevenue(String.format(java.util.Locale.US, "$%,.2f", resumen.ingresos()));
    }

    public EventoResponseDTO obtenerEventoPorSlug(String slug) {
        EventoEntity evento = eventoRepository.findBySlug(slug)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con slug: " + slug));
        if (!evento.isActivo()) {
            throw new ResourceNotFoundException("Evento no encontrado con slug: " + slug);
        }
        return mapToDTO(evento);
    }
}
