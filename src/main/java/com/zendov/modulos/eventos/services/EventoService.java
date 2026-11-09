package com.zendov.modulos.eventos.services;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantMigrationService;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.core.multitenancy.TenantFilter;
import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.SecurityHelper;
import com.zendov.core.security.SafeAssetUrlValidator;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.core.security.services.EventModuleCapabilityService;
import com.zendov.modulos.eventos.dtos.EventoRequestDTO;
import com.zendov.modulos.eventos.dtos.EventoResponseDTO;
import com.zendov.modulos.eventos.dtos.FormularioPublicoResponseDTO;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventConfigurationRepository;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.formularios.dtos.FormularioCampoResponseDTO;
import com.zendov.modulos.formularios.repositories.FormularioCampoRepository;
import com.zendov.modulos.formularios.services.FormularioCampoService;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.reportes.dtos.DashboardResumen;
import com.zendov.modulos.reportes.services.ReportesService;
import com.zendov.shared.enums.EstadoGrupoEnum;
import com.zendov.shared.enums.EstadoHospedajeEnum;
import com.zendov.shared.enums.EstadoPagoEnum;
import com.zendov.shared.enums.EstadoTransporteEnum;
import com.zendov.shared.enums.ModuloEnum;
import com.zendov.shared.enums.ModuloEstadoRegistry;
import com.zendov.modulos.pagos.services.TarifaConfigService;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.zendov.core.multitenancy.TenantMetadataCacheService;
import com.zendov.modulos.pagos.entities.AccountPayEntity;
import com.zendov.modulos.pagos.repositories.AccountPayRepository;
import com.zendov.modulos.participantes.utils.CodigoViajeGenerator;
import com.zendov.modulos.viajes.entities.TravelInformationEntity;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
    private final ParticipantRepository participantRepository;
    private final ParticipantStateContextService participantStateContextService;
    private final ReportesService reportesService;
    private final DataSource dataSource;
    private final TenantRunner tenantRunner;
    private final EventModuleCapabilityService eventModuleCapabilityService;
    private final TenantOwnershipGuard tenantOwnershipGuard;
    private final SecurityHelper securityHelper;
    private final TenantFilter tenantFilter;
    private final TarifaConfigService tarifaConfigService;
    private final SafeAssetUrlValidator safeAssetUrlValidator;
    @Autowired(required = false)
    private AccountPayRepository accountPayRepository;
    @Autowired(required = false)
    private TenantMetadataCacheService tenantMetadataCacheService;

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

    @Transactional
    public EventoResponseDTO editarEvento(UUID id, EventoRequestDTO requestDTO) {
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
        if (tenantMetadataCacheService != null) {
            tenantMetadataCacheService.evict(id);
            if (actualizado.getTenantId() != null) {
                tenantMetadataCacheService.evictByTenant(actualizado.getTenantId());
            }
        }
        if (eventModuleCapabilityService != null) {
            eventModuleCapabilityService.evict(id);
        }
        if (tenantOwnershipGuard != null) {
            tenantOwnershipGuard.evict(id);
            if (actualizado.getTenantId() != null) {
                tenantOwnershipGuard.evictByTenant(actualizado.getTenantId());
            }
        }
        if (tenantFilter != null && entidad.getTenantId() != null) {
            tenantFilter.evict(entidad.getTenantId());
        }
        log.info("Evento '{}' actualizado", actualizado.getNombre());

        boolean huboCambios = pagosAnterior != requestDTO.isRequierePagos()
                || gruposAnterior != requestDTO.isRequiereGrupos()
                || hotelesAnterior != requestDTO.isRequiereHoteles()
                || viajesAnterior != requestDTO.isRequiereViajes()
                || fotochecksAnterior != requestDTO.isRequiereFotochecks();
        if (huboCambios) {
            recalcularEstadosParticipantes(actualizado,
                    pagosAnterior, gruposAnterior, hotelesAnterior, viajesAnterior, fotochecksAnterior);
        }

        return mapToDTO(actualizado);
    }

    private void recalcularEstadosParticipantes(EventoEntity evento,
            boolean pagosAnterior, boolean gruposAnterior,
            boolean hotelesAnterior, boolean viajesAnterior,
            boolean fotochecksAnterior) {
        tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
            List<ParticipantsEntity> participantes = participantRepository.findAllWithRelations();
            if (participantes.isEmpty()) {
                log.info("Evento '{}': sin participantes, no se recalculan estados", evento.getNombre());
                return;
            }

            EventConfiguration config = evento.getConfiguration();
            if (config == null && evento.getId() != null) {
                config = eventConfigurationRepository.findByEventoId(evento.getId()).orElse(null);
            }
            final EventConfiguration finalConfig = config != null ? config
                    : EventConfiguration.defaultForEvento(evento);

            Map<UUID, AccountPayEntity> cuentasPorParticipante = null;
            if (!pagosAnterior && finalConfig.isPagosActivo() && accountPayRepository != null) {
                try {
                    cuentasPorParticipante = accountPayRepository.findAll().stream()
                            .filter(c -> c.getParticipante() != null && c.getParticipante().getId() != null)
                            .collect(Collectors.toMap(
                                    c -> c.getParticipante().getId(),
                                    Function.identity(),
                                    (a, b) -> a));
                } catch (Exception ex) {
                    log.warn("No se pudieron precargar cuentas de pago en lote: {}", ex.getMessage());
                }
            }

            List<ParticipantsEntity> modificados = new ArrayList<>();
            for (ParticipantsEntity p : participantes) {
                boolean modificado = false;

                // 1. PAGOS
                if (pagosAnterior && !finalConfig.isPagosActivo()) {
                    p.setEstadoPago(EstadoPagoEnum.NO_APLICA);
                    modificado = true;
                } else if (!pagosAnterior && finalConfig.isPagosActivo()) {
                    AccountPayEntity cuenta = cuentasPorParticipante != null ? cuentasPorParticipante.get(p.getId()) : null;
                    if (cuenta != null && cuenta.getEstado() != null
                            && cuenta.getEstado() != EstadoPagoEnum.NO_APLICA
                            && cuenta.getEstado() != EstadoPagoEnum.PENDIENTE) {
                        p.setEstadoPago(cuenta.getEstado());
                    } else if (p.getEstadoPago() == EstadoPagoEnum.NO_APLICA) {
                        p.setEstadoPago(EstadoPagoEnum.PENDIENTE);
                    }
                    modificado = true;
                }

                // 2. VIAJES
                if (viajesAnterior && !finalConfig.isViajesActivo()) {
                    p.setEstadoTransporte(EstadoTransporteEnum.NO_APLICA);
                    modificado = true;
                } else if (!viajesAnterior && finalConfig.isViajesActivo()) {
                    if (p.getTravelInformation() != null && tieneDatosTransporteAsignados(p.getTravelInformation())) {
                        p.setEstadoTransporte(EstadoTransporteEnum.ASIGNADO);
                    } else if (p.getEstadoTransporte() == EstadoTransporteEnum.NO_APLICA) {
                        p.setEstadoTransporte(EstadoTransporteEnum.PENDIENTE);
                    }
                    modificado = true;
                }

                // 3. GRUPOS
                if (gruposAnterior && !finalConfig.isGruposActivo()) {
                    p.setEstadoGrupo(EstadoGrupoEnum.NO_APLICA);
                    modificado = true;
                } else if (!gruposAnterior && finalConfig.isGruposActivo()) {
                    if (p.getGrupo() != null) {
                        p.setEstadoGrupo(EstadoGrupoEnum.ASIGNADO);
                    } else if (p.getEstadoGrupo() == EstadoGrupoEnum.NO_APLICA) {
                        p.setEstadoGrupo(EstadoGrupoEnum.PENDIENTE);
                    }
                    modificado = true;
                }

                // 4. HOTELES
                if (hotelesAnterior && !finalConfig.isHotelesActivo()) {
                    p.setEstadoHospedaje(EstadoHospedajeEnum.NO_APLICA);
                    modificado = true;
                } else if (!hotelesAnterior && finalConfig.isHotelesActivo()) {
                    if (p.getHabitacion() != null) {
                        p.setEstadoHospedaje(EstadoHospedajeEnum.ASIGNADO);
                    } else if (p.getEstadoHospedaje() == EstadoHospedajeEnum.NO_APLICA) {
                        p.setEstadoHospedaje(EstadoHospedajeEnum.PENDIENTE);
                    }
                    modificado = true;
                }

                // 5. FOTOCHECKS
                if (!fotochecksAnterior && finalConfig.isFotochecksActivo()) {
                    if (p.getCodigoViaje() == null || p.getCodigoViaje().isBlank()) {
                        p.setCodigoViaje(CodigoViajeGenerator.generar());
                        modificado = true;
                    }
                } else if (fotochecksAnterior != finalConfig.isFotochecksActivo()) {
                    modificado = true;
                }

                if (modificado) {
                    participantStateContextService.recalcularEstado(p, evento);
                    modificados.add(p);
                }
            }
            if (!modificados.isEmpty()) {
                participantRepository.saveAll(modificados);
            }

            if (!pagosAnterior && finalConfig.isPagosActivo() && tarifaConfigService != null) {
                try {
                    tarifaConfigService.sincronizarCuentasPendientes();
                    log.info("Evento '{}': cuentas de cobro sincronizadas tras habilitar módulo de pagos", evento.getNombre());
                } catch (Exception ex) {
                    log.error("Error al sincronizar cuentas de cobro para evento {}: {}", evento.getNombre(), ex.getMessage(), ex);
                }
            }

            log.info("Evento '{}': recalculados estados de {} participante(s)",
                    evento.getNombre(), modificados.size());
        });
    }

    private boolean tieneDatosTransporteAsignados(TravelInformationEntity ti) {
        if (ti == null) return false;
        return ti.getTipoTransporte() != null
                || (ti.getEmpresaTransporte() != null && !ti.getEmpresaTransporte().isBlank())
                || (ti.getNroVuelo() != null && !ti.getNroVuelo().isBlank());
    }

    @Transactional
    public void eliminarEvento(UUID id) {
        EventoEntity entidad = eventoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + id));

        entidad.setActivo(false);
        eventoRepository.save(entidad);
        if (tenantMetadataCacheService != null) {
            tenantMetadataCacheService.evict(id);
            if (entidad.getTenantId() != null) {
                tenantMetadataCacheService.evictByTenant(entidad.getTenantId());
            }
        }
        if (eventModuleCapabilityService != null) {
            eventModuleCapabilityService.evict(id);
        }
        if (tenantOwnershipGuard != null) {
            tenantOwnershipGuard.evict(id);
            if (entidad.getTenantId() != null) {
                tenantOwnershipGuard.evictByTenant(entidad.getTenantId());
            }
        }
        if (tenantFilter != null && entidad.getTenantId() != null) {
            tenantFilter.evict(entidad.getTenantId());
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
