package com.zendov.modulos.eventos.services;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantMigrationService;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.SecurityHelper;
import com.zendov.core.security.SafeAssetUrlValidator;
import com.zendov.modulos.eventos.dtos.EventoRequestDTO;
import com.zendov.modulos.eventos.dtos.EventoResponseDTO;
import com.zendov.modulos.eventos.dtos.FormularioPublicoResponseDTO;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.events.EventoActualizadoEvent;
import com.zendov.modulos.eventos.events.EventoEliminadoEvent;
import com.zendov.modulos.eventos.repositories.EventConfigurationRepository;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.formularios.dtos.FormularioCampoResponseDTO;
import com.zendov.modulos.formularios.repositories.FormularioCampoRepository;
import com.zendov.modulos.formularios.services.FormularioCampoService;
import com.zendov.modulos.reportes.dtos.DashboardResumen;
import com.zendov.modulos.reportes.services.ReportesService;
import com.zendov.shared.enums.ModuloEnum;
import com.zendov.shared.enums.ModuloEstadoRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;

@Slf4j
@Service
@RequiredArgsConstructor
public class EventoService {

    private final EventoRepository eventoRepository;
    private final EventConfigurationRepository eventConfigurationRepository;
    private final TenantMigrationService tenantMigrationService;
    private final FormularioCampoRepository formularioCampoRepository;
    private final FormularioCampoService formularioCampoService;
    private final ReportesService reportesService;
    private final DataSource dataSource;
    private final TenantRunner tenantRunner;
    private final SecurityHelper securityHelper;
    private final SafeAssetUrlValidator safeAssetUrlValidator;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final EventoParticipantesSyncService eventoParticipantesSyncService;
    private final PlatformTransactionManager transactionManager;

    @Transactional(readOnly = true)
    public List<EventoResponseDTO> obtenerTodosLosEventos() {
        CustomUserDetails currentUser = securityHelper != null ? securityHelper.getCurrentUserOrNull() : null;
        if (currentUser != null && !currentUser.isSuperAdmin()) {
            if (currentUser.getUserId() != null) {
                return eventoRepository.findActivosByOrganizador(currentUser.getUserId()).stream()
                        .map(e -> mapToDTO(e, true))
                        .collect(Collectors.toList());
            }
            return List.of();
        }
        return eventoRepository.findByActivoTrueWithConfiguration().stream()
                .map(e -> mapToDTO(e, true))
                .collect(Collectors.toList());
    }

    public EventoResponseDTO obtenerEventoPorId(UUID id) {
        EventoEntity evento = eventoRepository.findByIdAndActivoTrueWithConfiguration(id)
                .or(() -> eventoRepository.findById(id))
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + id));
        if (!evento.isActivo()) {
            throw new ResourceNotFoundException("Evento no encontrado con ID: " + id);
        }
        return mapToDTO(evento);
    }

    public EventoResponseDTO obtenerEventoPorIdBasico(UUID id) {
        EventoEntity evento = eventoRepository.findByIdAndActivoTrueWithConfiguration(id)
                .or(() -> eventoRepository.findById(id))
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

        if (requestDTO.getBannerUrl() != null && !requestDTO.getBannerUrl().isBlank()) {
            if (safeAssetUrlValidator != null && !safeAssetUrlValidator.isValid(requestDTO.getBannerUrl())) {
                throw new BadRequestException("La URL del banner no es válida o no pertenece al dominio autorizado");
            }
        }

        String tenantId = slugToTenantId(requestDTO.getSlug());

        EventoEntity entidad = new EventoEntity();
        entidad.setNombre(requestDTO.getNombre());
        entidad.setSlug(requestDTO.getSlug());
        entidad.setFechaInicio(requestDTO.getFechaInicio());
        entidad.setFechaFin(requestDTO.getFechaFin());
        entidad.setTenantId(tenantId);
        entidad.setBannerUrl(requestDTO.getBannerUrl());

        CustomUserDetails currentUser = securityHelper != null ? securityHelper.getCurrentUserOrNull() : null;
        if (currentUser != null && currentUser.getUserId() != null) {
            entidad.setOrganizadorId(currentUser.getUserId());
        }

        EventConfiguration config = EventConfiguration.builder()
                .evento(entidad)
                .pagosActivo(requestDTO.isRequierePagos())
                .gruposActivo(requestDTO.isRequiereGrupos())
                .hotelesActivo(requestDTO.isRequiereHoteles())
                .viajesActivo(requestDTO.isRequiereViajes())
                .boletosActivo(requestDTO.isRequiereBoletos())
                .notificacionesActivo(requestDTO.isRequiereCorreos())
                .fotochecksActivo(requestDTO.isRequiereFotochecks())
                .build();
        entidad.setConfiguration(config);
        if (requestDTO.getConfiguracion() != null && requestDTO.getConfiguracion().config() != null) {
            entidad.setFormConfig(requestDTO.getConfiguracion().config());
        }

        EventoEntity eventoGuardado = eventoRepository.saveAndFlush(entidad);
        log.info("Evento '{}' creado con slug '{}' y tenantId '{}' para organizador '{}'",
                eventoGuardado.getNombre(), eventoGuardado.getSlug(), tenantId, entidad.getOrganizadorId());

        try {
            tenantMigrationService.initDatabaseForTenant(tenantId);
            log.info("Schema '{}' provisionado exitosamente para el evento '{}'", tenantId, eventoGuardado.getNombre());
        } catch (Exception e) {
            log.error("Error al provisionar el schema del tenant '{}': {}", tenantId, e.getMessage(), e);
            eventoRepository.delete(eventoGuardado);
            throw new BadRequestException("No se pudo crear el esquema para el evento: " + e.getMessage());
        }

        if (requestDTO.getCamposIniciales() != null && !requestDTO.getCamposIniciales().isEmpty()) {
            tenantRunner.runInTenantContext(tenantId, () -> {
                formularioCampoService.actualizarCamposEnLote(requestDTO.getCamposIniciales());
                return null;
            });
            log.info("{} campos iniciales insertados atómicamente en lote para el evento '{}'",
                    requestDTO.getCamposIniciales().size(), eventoGuardado.getNombre());
        }

        reportesService.inicializarCacheEventoVacio(eventoGuardado.getId(), tenantId);

        return mapToDTO(eventoGuardado, true);
    }

    /**
     * Edita un evento (N-01).
     *
     * <p>
     * La transaccion solo cubre la persistencia (esquema global/public). El
     * recalculo masivo de estados de participantes y el calculo de metricas de
     * {@code mapToDTO} cruzan al esquema del tenant mediante {@link TenantRunner};
     * por el guard C-05 de ese componente deben ejecutarse DESPUES del commit y
     * sin transaccion activa. Por eso este metodo no es {@code @Transactional}:
     * usa un {@link TransactionTemplate} explicito (evita la auto-invocacion de
     * proxies de Spring).
     */
    public EventoResponseDTO editarEvento(UUID id, EventoRequestDTO requestDTO) {
        CambiosEvento cambios = new TransactionTemplate(transactionManager)
                .execute(status -> aplicarCambiosEvento(id, requestDTO));
        Objects.requireNonNull(cambios, "La transaccion de edicion no devolvio resultado");

        // Ya con la transaccion confirmada: sin tx activa, el TenantRunner puede cambiar de esquema.
        if (cambios.huboCambiosModulos() && eventoParticipantesSyncService != null) {
            eventoParticipantesSyncService.recalcularEstadosParticipantes(cambios.evento(),
                    cambios.pagosAnterior(), cambios.gruposAnterior(), cambios.hotelesAnterior(),
                    cambios.viajesAnterior(), cambios.fotochecksAnterior());
        }

        return mapToDTO(cambios.evento());
    }

    /**
     * Persiste los cambios del evento. Debe ejecutarse dentro de la transaccion
     * abierta por {@link #editarEvento}; no debe llamar al TenantRunner.
     */
    private CambiosEvento aplicarCambiosEvento(UUID id, EventoRequestDTO requestDTO) {
        EventoEntity entidad = eventoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + id));

        validarFechas(requestDTO.getFechaInicio(), requestDTO.getFechaFin());

        EventConfiguration config = entidad.getConfiguration();
        if (config == null) {
            config = eventConfigurationRepository.findByEventoId(id)
                    .orElseGet(() -> EventConfiguration.builder().evento(entidad).build());
            entidad.setConfiguration(config);
        }

        boolean pagosAnterior = config.isPagosActivo();
        boolean gruposAnterior = config.isGruposActivo();
        boolean hotelesAnterior = config.isHotelesActivo();
        boolean viajesAnterior = config.isViajesActivo();
        boolean fotochecksAnterior = config.isFotochecksActivo();

        entidad.setNombre(requestDTO.getNombre());
        entidad.setFechaInicio(requestDTO.getFechaInicio());
        entidad.setFechaFin(requestDTO.getFechaFin());
        if (requestDTO.getBannerUrl() != null) {
            entidad.setBannerUrl(requestDTO.getBannerUrl());
        }

        config.setPagosActivo(requestDTO.isRequierePagos());
        config.setGruposActivo(requestDTO.isRequiereGrupos());
        config.setHotelesActivo(requestDTO.isRequiereHoteles());
        config.setViajesActivo(requestDTO.isRequiereViajes());
        config.setBoletosActivo(requestDTO.isRequiereBoletos());
        config.setNotificacionesActivo(requestDTO.isRequiereCorreos());
        config.setFotochecksActivo(requestDTO.isRequiereFotochecks());

        EventoEntity actualizado = eventoRepository.save(entidad);
        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new EventoActualizadoEvent(id, actualizado.getTenantId()));
        }
        log.info("Evento '{}' actualizado", actualizado.getNombre());

        boolean huboCambios = pagosAnterior != requestDTO.isRequierePagos()
                || gruposAnterior != requestDTO.isRequiereGrupos()
                || hotelesAnterior != requestDTO.isRequiereHoteles()
                || viajesAnterior != requestDTO.isRequiereViajes()
                || fotochecksAnterior != requestDTO.isRequiereFotochecks();

        return new CambiosEvento(actualizado, huboCambios,
                pagosAnterior, gruposAnterior, hotelesAnterior, viajesAnterior, fotochecksAnterior);
    }

    /** Resultado de la transaccion de edicion: entidad persistida y estado previo de los modulos. */
    private record CambiosEvento(EventoEntity evento, boolean huboCambiosModulos,
            boolean pagosAnterior, boolean gruposAnterior, boolean hotelesAnterior,
            boolean viajesAnterior, boolean fotochecksAnterior) {
    }

    @Transactional
    public void eliminarEvento(UUID id) {
        EventoEntity entidad = eventoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + id));

        entidad.setActivo(false);
        eventoRepository.save(entidad);
        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new EventoEliminadoEvent(id, entidad.getTenantId()));
        }
        log.info("Evento '{}' eliminado lógicamente (activo=false)", entidad.getNombre());
    }

    private String slugToTenantId(String slug) {
        return "evt_" + slug.toLowerCase()
                .replaceAll("[^a-z0-9_]", "_")
                .replaceAll("_+", "_")
                .replaceAll("^_|_$", "");
    }

    private void validarFechas(LocalDate fechaInicio, LocalDate fechaFin) {
        if (fechaInicio != null && fechaFin != null && fechaFin.isBefore(fechaInicio)) {
            throw new BadRequestException("La fecha de fin no puede ser anterior a la fecha de inicio.");
        }
    }

    private EventoResponseDTO mapToDTO(EventoEntity entidad) {
        return mapToDTO(entidad, false);
    }

    private EventoResponseDTO mapToDTO(EventoEntity entidad, boolean esNuevo) {
        EventoResponseDTO dto = new EventoResponseDTO();
        dto.setId(entidad.getId());
        dto.setNombre(entidad.getNombre());
        dto.setSlug(entidad.getSlug());
        dto.setFechaInicio(entidad.getFechaInicio());
        dto.setFechaFin(entidad.getFechaFin());

        EventConfiguration config = entidad.getConfiguration();
        if (config == null && entidad.getId() != null) {
            config = eventConfigurationRepository.findByEventoId(entidad.getId()).orElse(null);
        }
        if (config == null) {
            config = entidad.getOrCreateConfiguration();
        }

        boolean pagos = config != null ? config.isPagosActivo() : false;
        boolean grupos = config != null ? config.isGruposActivo() : false;
        boolean hoteles = config != null ? config.isHotelesActivo() : false;
        boolean viajes = config != null ? config.isViajesActivo() : false;
        boolean boletos = config != null ? config.isBoletosActivo() : false;
        boolean notificaciones = config != null ? config.isNotificacionesActivo() : false;
        boolean fotochecks = config != null ? config.isFotochecksActivo() : false;

        dto.setRequierePagos(pagos);
        dto.setRequiereGrupos(grupos);
        dto.setRequiereHoteles(hoteles);
        dto.setRequiereViajes(viajes);
        dto.setRequiereBoletos(boletos);
        dto.setRequiereCorreos(notificaciones);
        dto.setRequiereFotochecks(fotochecks);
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
        if (pagos) {
            modulos.put("pagos", ModuloEstadoRegistry.estadosDe(ModuloEnum.PAGOS));
        }
        if (grupos) {
            modulos.put("grupos", ModuloEstadoRegistry.estadosDe(ModuloEnum.GRUPOS));
        }
        if (hoteles) {
            modulos.put("hospedaje", ModuloEstadoRegistry.estadosDe(ModuloEnum.HOSPEDAJE));
        }
        if (viajes) {
            modulos.put("viajes", ModuloEstadoRegistry.estadosDe(ModuloEnum.VIAJES));
        }
        if (boletos) {
            modulos.put("boletos", ModuloEstadoRegistry.estadosDe(ModuloEnum.BOLETOS));
        }
        if (notificaciones) {
            modulos.put("correos", ModuloEstadoRegistry.estadosDe(ModuloEnum.CORREOS));
        }
        if (fotochecks) {
            modulos.put("fotochecks", ModuloEstadoRegistry.estadosDe(ModuloEnum.FOTOCHECKS));
        }
        dto.setModulosHabilitados(modulos);

        dto.setFormConfig(entidad.getFormConfig());
        dto.setBannerUrl(entidad.getBannerUrl());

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
            log.warn("Error al completar métricas para el evento '{}' (ID: {}): {}", evento.getNombre(), evento.getId(),
                    e.getMessage());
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

    // ==========================================================
    // Formulario de registro — lectura pública
    // ==========================================================

    public FormularioPublicoResponseDTO obtenerFormularioPublico(String slug) {
        if (slug == null || slug.isBlank()) {
            throw new ResourceNotFoundException("Slug no especificado");
        }
        String cleanSlug = slug.toLowerCase().trim();

        EventoEntity evento = eventoRepository.findBySlug(cleanSlug)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con slug: " + cleanSlug));
        if (!evento.isActivo()) {
            throw new ResourceNotFoundException("Evento no encontrado con slug: " + cleanSlug);
        }

        String tenantId = evento.getTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            log.warn("[Formulario] El evento '{}' (slug: '{}') no tiene tenant_id: se devuelve sin campos",
                    evento.getId(), cleanSlug);
            return new FormularioPublicoResponseDTO(
                    evento.getId(),
                    evento.getSlug(),
                    List.of(),
                    evento.getFormConfig(),
                    evento.getBannerUrl(),
                    evento.getNombre(),
                    evento.getFechaInicio(),
                    evento.getFechaFin());
        }

        List<FormularioCampoResponseDTO> campos = tenantRunner.runInTenantContext(
                tenantId,
                () -> formularioCampoService.listarCampos());

        FormularioPublicoResponseDTO dto = new FormularioPublicoResponseDTO(
                evento.getId(),
                evento.getSlug(),
                campos,
                evento.getFormConfig(),
                evento.getBannerUrl(),
                evento.getNombre(),
                evento.getFechaInicio(),
                evento.getFechaFin());
        return dto;
    }

    // ==========================================================
    // Formulario de registro — escritura (administrador)
    // ==========================================================

    @Transactional
    public void actualizarFormConfig(UUID eventoId, JsonNode config) {
        if (config == null || config.isNull()) {
            throw new BadRequestException("La configuración no puede ser null");
        }
        if (!config.isObject()) {
            throw new BadRequestException("La configuración debe ser un objeto JSON");
        }

        // Si el frontend envía { "config": { ... } }, desenvolvemos el objeto interno
        JsonNode configFinal = config;
        if (config.hasNonNull("config") && config.get("config").isObject()) {
            configFinal = config.get("config");
        }

        if (configFinal.hasNonNull("logoUrl")) {
            String logoUrl = configFinal.get("logoUrl").asText();
            if (logoUrl != null && !logoUrl.isBlank() && safeAssetUrlValidator != null && !safeAssetUrlValidator.isValid(logoUrl)) {
                throw new BadRequestException("La URL del logo no es válida o no pertenece al dominio autorizado");
            }
        }
        if (configFinal.hasNonNull("fondoUrl")) {
            String fondoUrl = configFinal.get("fondoUrl").asText();
            if (fondoUrl != null && !fondoUrl.isBlank() && safeAssetUrlValidator != null && !safeAssetUrlValidator.isValid(fondoUrl)) {
                throw new BadRequestException("La URL del fondo no es válida o no pertenece al dominio autorizado");
            }
        }

        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        evento.setFormConfig(configFinal);
        eventoRepository.save(evento);
    }

    @Transactional
    public EventoResponseDTO actualizarBanner(UUID id, String bannerUrl) {
        if (bannerUrl != null && !bannerUrl.isBlank()) {
            if (safeAssetUrlValidator != null && !safeAssetUrlValidator.isValid(bannerUrl)) {
                throw new BadRequestException("La URL del banner no es válida o no pertenece al dominio autorizado");
            }
        }
        EventoEntity entidad = eventoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + id));

        entidad.setBannerUrl(bannerUrl);
        EventoEntity actualizado = eventoRepository.save(entidad);
        log.info("Banner del evento '{}' actualizado", actualizado.getNombre());
        return mapToDTO(actualizado);
    }
}
