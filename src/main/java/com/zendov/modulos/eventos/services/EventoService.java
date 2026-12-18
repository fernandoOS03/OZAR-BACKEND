package com.zendov.modulos.eventos.services;

import com.zendov.core.config.CacheConfig;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.EventFinishedException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantMigrationService;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.SecurityHelper;
import com.zendov.core.security.SafeAssetUrlValidator;
import com.zendov.core.security.jwt.UserSessionService;
import com.zendov.modulos.eventos.dtos.EventoRequestDTO;
import com.zendov.modulos.eventos.dtos.EventoResponseDTO;
import com.zendov.modulos.eventos.dtos.FormularioPublicoResponseDTO;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.enums.EstadoEvento;
import com.zendov.modulos.eventos.events.EventoActualizadoEvent;
import com.zendov.modulos.eventos.events.EventoEliminadoEvent;
import com.zendov.modulos.eventos.repositories.EventConfigurationRepository;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.scanner.repositories.StaffRepository;
import com.zendov.modulos.formularios.dtos.FormularioCampoResponseDTO;
import com.zendov.modulos.formularios.repositories.FormularioCampoRepository;
import com.zendov.modulos.formularios.services.FormularioCampoService;
import com.zendov.modulos.pagos.services.CanalPagoService;
import com.zendov.modulos.reportes.dtos.DashboardResumen;
import com.zendov.modulos.reportes.services.ReportesService;
import com.zendov.shared.enums.ModuloEnum;
import com.zendov.shared.enums.ModuloEstadoRegistry;
import com.zendov.shared.services.AlmacenamientoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import com.zendov.modulos.eventos.utils.FormConfigFechaHelper;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;

@Slf4j
@Service
@RequiredArgsConstructor
public class EventoService {

    private static final Pattern VALID_SLUG_PATTERN = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");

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
    private final AlmacenamientoService almacenamientoService;
    private final CanalPagoService canalPagoService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private StaffRepository staffRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private UserSessionService userSessionService;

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
        return crearEvento(requestDTO, null);
    }

    public EventoResponseDTO crearEvento(EventoRequestDTO requestDTO, MultipartFile banner) {
        String slug = requestDTO.getSlug();
        if (slug == null || slug.length() < 3 || slug.length() > 50 || !VALID_SLUG_PATTERN.matcher(slug).matches()) {
            throw new BadRequestException(
                    "El slug debe tener entre 3 y 50 caracteres y contener solo letras minúsculas, números y guiones simples.");
        }
        String tenantId = slugToTenantId(slug);

        if (requestDTO.getConfiguracion() != null && requestDTO.getConfiguracion().config() != null) {
            FormConfigFechaHelper.validarFechasEnFormConfig(requestDTO.getConfiguracion().config());
            validarUrlsFormConfig(requestDTO.getConfiguracion().config());
        }
        if (requestDTO.getCamposIniciales() != null && !requestDTO.getCamposIniciales().isEmpty()
                && formularioCampoService != null) {
            formularioCampoService.validarLoteInicialEnMemoria(requestDTO.getCamposIniciales());
        }

        boolean tieneBannerArchivo = banner != null && !banner.isEmpty();
        CustomUserDetails currentUser = securityHelper != null ? securityHelper.getCurrentUserOrNull() : null;
        UUID organizadorId = currentUser != null ? currentUser.getUserId() : null;

        if (tieneBannerArchivo) {
            if (organizadorId == null) {
                throw new BadRequestException("Se requiere una sesión de usuario autenticada para subir el banner del evento.");
            }
            if (almacenamientoService == null) {
                throw new BadRequestException("El servicio de almacenamiento no está disponible.");
            }
        } else if (requestDTO.getBannerUrl() != null && !requestDTO.getBannerUrl().isBlank()) {
            if (safeAssetUrlValidator != null && !safeAssetUrlValidator.isValid(requestDTO.getBannerUrl())) {
                throw new BadRequestException("La URL del banner no es válida o no pertenece al dominio autorizado");
            }
        }

        if (eventoRepository.existsBySlugOrTenantId(slug, tenantId)) {
            throw new BadRequestException("El slug '" + slug + "' ya está en uso.");
        }

        String bannerSubidoUrl = null;
        if (tieneBannerArchivo) {
            bannerSubidoUrl = almacenamientoService.subirBannerNuevoEvento(banner, organizadorId);
        }

        EventoEntity entidad = new EventoEntity();
        entidad.setNombre(requestDTO.getNombre());
        entidad.setSlug(requestDTO.getSlug());
        entidad.setTenantId(tenantId);
        entidad.setBannerUrl(bannerSubidoUrl != null ? bannerSubidoUrl : requestDTO.getBannerUrl());

        if (organizadorId != null) {
            entidad.setOrganizadorId(organizadorId);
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
                .checkinActivo(requestDTO.isRequiereCheckin())
                .build();
        entidad.setConfiguration(config);
        if (requestDTO.getConfiguracion() != null && requestDTO.getConfiguracion().config() != null) {
            entidad.setFormConfig(requestDTO.getConfiguracion().config());
        }

        EventoEntity eventoGuardado;
        try {
            if (transactionManager != null) {
                eventoGuardado = new TransactionTemplate(transactionManager)
                        .execute(status -> persistirEventoYEsquemaAtomico(entidad, tenantId, requestDTO));
            } else {
                eventoGuardado = persistirEventoYEsquemaAtomico(entidad, tenantId, requestDTO);
            }
            Objects.requireNonNull(eventoGuardado, "La transacción de creación no devolvió resultado");
        } catch (Exception ex) {
            log.error("Error durante la creación atómica del evento '{}' (tenant '{}'): {}",
                    requestDTO.getNombre(), tenantId, ex.getMessage(), ex);
            if (tenantMigrationService != null) {
                tenantMigrationService.evictTenant(tenantId);
            }
            if (bannerSubidoUrl != null && !bannerSubidoUrl.isBlank()
                    && almacenamientoService != null && organizadorId != null) {
                try {
                    almacenamientoService.eliminarArchivoPorUrl(bannerSubidoUrl, organizadorId);
                } catch (Exception rollbackEx) {
                    log.warn("[Rollback evento] No se pudo eliminar el banner huérfano '{}' en R2: {}",
                            bannerSubidoUrl, rollbackEx.getMessage());
                }
            }
            if (ex instanceof RuntimeException runtimeEx) {
                throw runtimeEx;
            }
            throw new IllegalStateException("No se pudo crear el evento: " + ex.getMessage(), ex);
        }

        if (tenantMigrationService != null) {
            tenantMigrationService.marcarTenantMigrado(tenantId);
        }
        if (reportesService != null) {
            reportesService.inicializarCacheEventoVacio(eventoGuardado.getId(), tenantId);
        }

        return mapToDTO(eventoGuardado, true);
    }

    private EventoEntity persistirEventoYEsquemaAtomico(
            EventoEntity entidad,
            String tenantId,
            EventoRequestDTO requestDTO) {
        EventoEntity eventoGuardado = eventoRepository.saveAndFlush(entidad);
        log.info("Evento '{}' creado con slug '{}' y tenantId '{}' para organizador '{}'",
                eventoGuardado.getNombre(), eventoGuardado.getSlug(), tenantId, entidad.getOrganizadorId());

        tenantMigrationService.provisionarEsquemaNuevo(tenantId);
        log.info("Schema '{}' provisionado exitosamente para el evento '{}'", tenantId, eventoGuardado.getNombre());

        if (requestDTO.getCamposIniciales() != null && !requestDTO.getCamposIniciales().isEmpty()
                && formularioCampoService != null) {
            formularioCampoService.insertarCamposInicialesEnEsquema(tenantId, requestDTO.getCamposIniciales());
        }

        if (requestDTO.isRequierePagos() && canalPagoService != null) {
            canalPagoService.sembrarCanalesInicialesEnEsquema(tenantId);
        }

        return eventoGuardado;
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
    @CacheEvict(value = CacheConfig.FORMULARIO_PUBLICO_CACHE, allEntries = true)
    public EventoResponseDTO editarEvento(UUID id, EventoRequestDTO requestDTO) {
        CambiosEvento cambios = new TransactionTemplate(transactionManager)
                .execute(status -> aplicarCambiosEvento(id, requestDTO));
        Objects.requireNonNull(cambios, "La transaccion de edicion no devolvio resultado");

        if (!cambios.pagosAnterior() && requestDTO.isRequierePagos() && canalPagoService != null) {
            canalPagoService.sembrarCanalesInicialesEnEsquema(cambios.evento().getTenantId());
        }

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
        if (entidad.isFinalizado()) {
            throw new EventFinishedException("El evento está finalizado en modo solo lectura. Reábrelo para realizar cambios.");
        }

        if (requestDTO.getConfiguracion() != null && requestDTO.getConfiguracion().config() != null) {
            FormConfigFechaHelper.validarFechasEnFormConfig(requestDTO.getConfiguracion().config());
            validarUrlsFormConfig(requestDTO.getConfiguracion().config());
        }
        if (requestDTO.getBannerUrl() != null && !requestDTO.getBannerUrl().isBlank()) {
            if (safeAssetUrlValidator != null && !safeAssetUrlValidator.isValid(requestDTO.getBannerUrl())) {
                throw new BadRequestException("La URL del banner no es válida o no pertenece al dominio autorizado");
            }
        }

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
        config.setCheckinActivo(requestDTO.isRequiereCheckin());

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
    @CacheEvict(value = CacheConfig.FORMULARIO_PUBLICO_CACHE, allEntries = true)
    public void eliminarEvento(UUID id) {
        EventoEntity entidad = eventoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + id));

        entidad.setActivo(false);
        eventoRepository.save(entidad);
        invalidarSesionesStaffEvento(id);
        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new EventoEliminadoEvent(id, entidad.getTenantId()));
        }
        log.info("Evento '{}' eliminado lógicamente (activo=false)", entidad.getNombre());
    }

    @Transactional
    @CacheEvict(value = CacheConfig.FORMULARIO_PUBLICO_CACHE, allEntries = true)
    public EventoResponseDTO finalizarEvento(UUID id) {
        EventoEntity entidad = eventoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + id));
        if (!entidad.isActivo()) {
            throw new ResourceNotFoundException("Evento no encontrado con ID: " + id);
        }

        entidad.setEstadoEvento(EstadoEvento.FINALIZADO);
        entidad.setFinalizadoAt(OffsetDateTime.now(ZoneOffset.UTC));
        EventoEntity guardado = eventoRepository.save(entidad);
        invalidarSesionesStaffEvento(id);
        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new EventoActualizadoEvent(id, guardado.getTenantId()));
        }
        log.info("Evento '{}' marcado como FINALIZADO", guardado.getNombre());
        return mapToDTO(guardado, true);
    }

    @Transactional
    @CacheEvict(value = CacheConfig.FORMULARIO_PUBLICO_CACHE, allEntries = true)
    public EventoResponseDTO reabrirEvento(UUID id) {
        EventoEntity entidad = eventoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + id));
        if (!entidad.isActivo()) {
            throw new ResourceNotFoundException("Evento no encontrado con ID: " + id);
        }

        entidad.setEstadoEvento(EstadoEvento.ACTIVO);
        entidad.setFinalizadoAt(null);
        EventoEntity guardado = eventoRepository.save(entidad);
        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new EventoActualizadoEvent(id, guardado.getTenantId()));
        }
        log.info("Evento '{}' reabierto a estado ACTIVO", guardado.getNombre());
        return mapToDTO(guardado, true);
    }

    private void invalidarSesionesStaffEvento(UUID eventoId) {
        if (staffRepository != null && eventoId != null) {
            List<UUID> staffIds = staffRepository.findIdsByEventoId(eventoId);
            staffRepository.incrementTokenVersionByEventoId(eventoId);
            if (userSessionService != null && staffIds != null && !staffIds.isEmpty()) {
                userSessionService.invalidateStaffAll(staffIds);
            }
        }
    }

    private String slugToTenantId(String slug) {
        return "evt_" + slug.toLowerCase()
                .replaceAll("[^a-z0-9_]", "_")
                .replaceAll("_+", "_")
                .replaceAll("^_|_$", "");
    }

    private EventoResponseDTO mapToDTO(EventoEntity entidad) {
        return mapToDTO(entidad, false);
    }

    private EventoResponseDTO mapToDTO(EventoEntity entidad, boolean esNuevo) {
        EventoResponseDTO dto = new EventoResponseDTO();
        dto.setId(entidad.getId());
        dto.setNombre(entidad.getNombre());
        dto.setSlug(entidad.getSlug());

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
        boolean checkin = config != null ? config.isCheckinActivo() : false;

        dto.setRequierePagos(pagos);
        dto.setRequiereGrupos(grupos);
        dto.setRequiereHoteles(hoteles);
        dto.setRequiereViajes(viajes);
        dto.setRequiereBoletos(boletos);
        dto.setRequiereCorreos(notificaciones);
        dto.setRequiereFotochecks(fotochecks);
        dto.setRequiereCheckin(checkin);
        dto.setTenantId(entidad.getTenantId());
        dto.setStatus(entidad.isActivo() ? "Activo" : "Inactivo");
        EstadoEvento estadoEvento = entidad.getEstadoEvento() != null ? entidad.getEstadoEvento() : EstadoEvento.ACTIVO;
        dto.setEstadoEvento(estadoEvento.name());
        dto.setFinalizadoAt(entidad.getFinalizadoAt());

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
        if (checkin) {
            modulos.put("checkin", ModuloEstadoRegistry.estadosDe(ModuloEnum.CHECKIN));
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
                BigDecimal ingresos = resumen.ingresos() != null ? resumen.ingresos() : BigDecimal.ZERO;
                dto.setRevenue(String.format(Locale.US, "$%,.2f", ingresos));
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
        String cleanSlug = slug != null ? slug.toLowerCase().trim() : "";
        EventoEntity evento = eventoRepository.findBySlug(cleanSlug)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con slug: " + cleanSlug));
        if (!evento.isActivo()) {
            throw new ResourceNotFoundException("Evento no encontrado con slug: " + cleanSlug);
        }
        return mapToDTO(evento, true);
    }

    // ==========================================================
    // Formulario de registro — lectura pública
    // ==========================================================

    @Cacheable(value = CacheConfig.FORMULARIO_PUBLICO_CACHE, key = "#slug == null ? '' : #slug.toLowerCase().trim()")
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

        String estadoEventoStr = evento.getEstadoEvento() != null ? evento.getEstadoEvento().name() : EstadoEvento.ACTIVO.name();
        if (evento.isFinalizado()) {
            return new FormularioPublicoResponseDTO(
                    evento.getId(),
                    evento.getSlug(),
                    List.of(),
                    evento.getFormConfig(),
                    evento.getBannerUrl(),
                    evento.getNombre(),
                    estadoEventoStr);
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
                    estadoEventoStr);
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
                estadoEventoStr);
        return dto;
    }

    // ==========================================================
    // Formulario de registro — escritura (administrador)
    // ==========================================================

    @Transactional
    @CacheEvict(value = CacheConfig.FORMULARIO_PUBLICO_CACHE, allEntries = true)
    public void actualizarFormConfig(UUID eventoId, JsonNode config) {
        if (config == null || config.isNull()) {
            throw new BadRequestException("La configuración no puede ser null");
        }
        if (!config.isObject()) {
            throw new BadRequestException("La configuración debe ser un objeto JSON");
        }

        // Si el frontend envía { "config": { ... } }, desenvolvemos el objeto interno
        JsonNode configFinal = FormConfigFechaHelper.unwrapConfig(config);
        FormConfigFechaHelper.validarFechasEnFormConfig(configFinal);
        validarUrlsFormConfig(configFinal);

        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));
        if (evento.isFinalizado()) {
            throw new EventFinishedException("El evento está finalizado en modo solo lectura. Reábrelo para realizar cambios.");
        }

        evento.setFormConfig(configFinal);
        eventoRepository.save(evento);
    }

    private void validarUrlsFormConfig(JsonNode config) {
        JsonNode configFinal = FormConfigFechaHelper.unwrapConfig(config);
        if (configFinal == null || !configFinal.isObject()) {
            return;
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
    }

    @CacheEvict(value = CacheConfig.FORMULARIO_PUBLICO_CACHE, allEntries = true)
    public EventoResponseDTO actualizarBanner(UUID id, String bannerUrl) {
        if (bannerUrl != null && !bannerUrl.isBlank()) {
            if (safeAssetUrlValidator != null && !safeAssetUrlValidator.isValid(bannerUrl)) {
                throw new BadRequestException("La URL del banner no es válida o no pertenece al dominio autorizado");
            }
        }

        EventoEntity actualizado;
        if (transactionManager != null) {
            actualizado = new TransactionTemplate(transactionManager)
                    .execute(status -> persistirBannerYPublicarEvento(id, bannerUrl));
        } else {
            actualizado = persistirBannerYPublicarEvento(id, bannerUrl);
        }
        Objects.requireNonNull(actualizado, "La transacción de actualización de banner no devolvió resultado");
        return mapToDTO(actualizado);
    }

    private EventoEntity persistirBannerYPublicarEvento(UUID id, String bannerUrl) {
        EventoEntity entidad = eventoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + id));
        if (entidad.isFinalizado()) {
            throw new EventFinishedException("El evento está finalizado en modo solo lectura. Reábrelo para realizar cambios.");
        }

        entidad.setBannerUrl(bannerUrl);
        EventoEntity actualizado = eventoRepository.save(entidad);
        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new EventoActualizadoEvent(id, actualizado.getTenantId()));
        }
        log.info("Banner del evento '{}' actualizado", actualizado.getNombre());
        return actualizado;
    }
}
