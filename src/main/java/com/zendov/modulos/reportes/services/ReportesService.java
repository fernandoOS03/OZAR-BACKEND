package com.zendov.modulos.reportes.services;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.zendov.core.config.CacheConfig;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.formularios.entities.FormularioCampoEntity;
import com.zendov.modulos.formularios.repositories.FormularioCampoRepository;
import com.zendov.modulos.reportes.dtos.*;
import com.zendov.modulos.reportes.repositories.DashboardQueryRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * Servicio de reportería y métricas consolidadas (TENANT-02 / C-05 / M-18).
 * Los métodos orquestadores NO son @Transactional a nivel de clase ni de método:
 * la lectura en esquema 'public' (EventoEntity) usa una transacción corta de Spring Data
 * y luego TenantRunner abre REQUIRES_NEW en el esquema del tenant sin retener dos conexiones
 * simultáneas del pool HikariCP.
 *
 * M-18:
 * - Se separa en DashboardQueryRepository (SQL) y DashboardAssembler (DTOs).
 * - Las consultas principales propagan excepciones (DataAccessException -> 500) en lugar de ocultar errores con 0.
 * - Las cachés están unificadas con Caffeine / CacheManager con TTL de 60 segundos.
 */
@Slf4j
@Service
public class ReportesService {

    private static final int MAX_CACHE_ENTRIES = 200;

    private final EventoRepository eventoRepository;
    private final FormularioCampoRepository formularioCampoRepository;
    private final TenantRunner tenantRunner;
    private final DashboardQueryRepository queryRepository;
    private final DashboardAssembler assembler;
    private final CacheManager cacheManager;

    private final com.github.benmanes.caffeine.cache.Cache<UUID, DashboardResumen> resumenCaffeine;
    private final com.github.benmanes.caffeine.cache.Cache<UUID, DashboardResponse> dashboardCaffeine;
    private final Map<UUID, DashboardResumen> resumenCache;
    private final Map<UUID, DashboardResponse> dashboardCache;

    @PersistenceContext
    private EntityManager entityManager;

    private DashboardQueryRepository lazyQueryRepository;
    private DashboardAssembler lazyAssembler;

    @Autowired
    public ReportesService(EventoRepository eventoRepository,
            FormularioCampoRepository formularioCampoRepository,
            TenantRunner tenantRunner,
            DashboardQueryRepository queryRepository,
            DashboardAssembler assembler,
            @Autowired(required = false) CacheManager cacheManager) {
        this.eventoRepository = eventoRepository;
        this.formularioCampoRepository = formularioCampoRepository;
        this.tenantRunner = tenantRunner;
        this.queryRepository = queryRepository;
        this.assembler = assembler;
        this.cacheManager = cacheManager;
        this.resumenCaffeine = resolveResumenCaffeine(cacheManager);
        this.dashboardCaffeine = resolveDashboardCaffeine(cacheManager);
        this.resumenCache = this.resumenCaffeine.asMap();
        this.dashboardCache = this.dashboardCaffeine.asMap();
    }

    public ReportesService(EventoRepository eventoRepository,
            FormularioCampoRepository formularioCampoRepository,
            TenantRunner tenantRunner) {
        this(eventoRepository, formularioCampoRepository, tenantRunner, null, null, null);
    }

    public ReportesService(EventoRepository eventoRepository,
            FormularioCampoRepository formularioCampoRepository,
            TenantRunner tenantRunner,
            com.zendov.core.multitenancy.TenantMigrationService tenantMigrationService) {
        this(eventoRepository, formularioCampoRepository, tenantRunner);
    }

    @SuppressWarnings("unchecked")
    private com.github.benmanes.caffeine.cache.Cache<UUID, DashboardResumen> resolveResumenCaffeine(CacheManager cacheManager) {
        if (cacheManager != null) {
            org.springframework.cache.Cache springCache = cacheManager.getCache(CacheConfig.RESUMEN_CACHE);
            if (springCache != null && springCache.getNativeCache() instanceof com.github.benmanes.caffeine.cache.Cache<?, ?> nativeCache) {
                return (com.github.benmanes.caffeine.cache.Cache<UUID, DashboardResumen>) nativeCache;
            }
        }
        return Caffeine.newBuilder()
                .maximumSize(MAX_CACHE_ENTRIES)
                .expireAfterWrite(60, TimeUnit.SECONDS)
                .executor(Runnable::run)
                .build();
    }

    @SuppressWarnings("unchecked")
    private com.github.benmanes.caffeine.cache.Cache<UUID, DashboardResponse> resolveDashboardCaffeine(CacheManager cacheManager) {
        if (cacheManager != null) {
            org.springframework.cache.Cache springCache = cacheManager.getCache(CacheConfig.DASHBOARD_CACHE);
            if (springCache != null && springCache.getNativeCache() instanceof com.github.benmanes.caffeine.cache.Cache<?, ?> nativeCache) {
                return (com.github.benmanes.caffeine.cache.Cache<UUID, DashboardResponse>) nativeCache;
            }
        }
        return Caffeine.newBuilder()
                .maximumSize(MAX_CACHE_ENTRIES)
                .expireAfterWrite(60, TimeUnit.SECONDS)
                .executor(Runnable::run)
                .build();
    }

    private DashboardQueryRepository getQueryRepository() {
        if (queryRepository != null) {
            return queryRepository;
        }
        if (lazyQueryRepository == null) {
            lazyQueryRepository = new DashboardQueryRepository(entityManager);
        } else if (entityManager != null) {
            lazyQueryRepository.setEntityManager(entityManager);
        }
        return lazyQueryRepository;
    }

    private DashboardAssembler getAssembler() {
        if (assembler != null) {
            return assembler;
        }
        if (lazyAssembler == null) {
            lazyAssembler = new DashboardAssembler();
        }
        return lazyAssembler;
    }

    public DashboardResponse obtenerDashboard(UUID eventoId) {
        DashboardResponse cachedDashboard = dashboardCache.get(eventoId);
        if (cachedDashboard != null) {
            return cachedDashboard;
        }

        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        DashboardResponse response = tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
            DashboardQueryRepository repo = getQueryRepository();
            DashboardAssembler asm = getAssembler();

            // 1. Resumen y Estados (Crítico: no se silencia excepción)
            Object[] resumenRow = repo.consultarResumenYEstadosRaw();
            DashboardAssembler.ResumenYEstados resumenYEstados = asm.ensamblarResumenYEstados(resumenRow);

            // 2. Registros por Día (Crítico: no se silencia excepción)
            List<Object[]> registrosRows = repo.consultarRegistrosPorDiaRaw();
            List<RegistroPorDiaDTO> registrosPorDia = asm.ensamblarRegistrosPorDia(registrosRows);

            // 3. Precálculo de analítica dinámica
            List<FormularioCampoEntity> campos = formularioCampoRepository.findAllByOrderByOrdenAsc();
            List<String> llavesAnaliticas = asm.extraerLlavesAnaliticas(campos);
            Set<String> checkboxKeys = asm.extraerCheckboxKeys(campos);

            List<Object[]> dataPointsRows = llavesAnaliticas.isEmpty()
                    ? Collections.emptyList()
                    : repo.consultarDataPointsAgregados(llavesAnaliticas);
            DashboardAssembler.PrecalculoAnaliticaDTO precalculo = asm.ensamblarPrecalculo(dataPointsRows, checkboxKeys);

            Map<String, List<DataPointDTO>> cachedDataPoints = precalculo.dataPoints();
            Map<String, Long> totalParticipantesPorLlave = precalculo.totalParticipantesPorLlave();

            // 4. Demografía (con fallback a consulta específica si faltan llaves clave)
            List<Object[]> fallbackRows = asm.necesitaFallbackDemografia(cachedDataPoints)
                    ? repo.consultarDemografiaFallbackRaw()
                    : Collections.emptyList();
            DashboardDemografia demografia = asm.ensamblarDemografia(cachedDataPoints, fallbackRows);

            // 5. Campos dinámicos y Gráficos
            List<CampoAnaliticaDTO> camposDinamicos = asm.ensamblarCamposDinamicos(campos, cachedDataPoints);
            List<GraficoDinamicoDTO> graficos = asm.ensamblarGraficosDinamicos(campos, cachedDataPoints, totalParticipantesPorLlave);

            // 6. Módulos secundarios (si alguno opcional falla, se marca parcial=true sin ocultar el error)
            boolean esParcial = false;

            List<HotelOcupacionDTO> hoteles = Collections.emptyList();
            if (evento.isRequiereHoteles()) {
                try {
                    hoteles = asm.ensamblarHoteles(repo.consultarHotelesRaw());
                } catch (Exception e) {
                    log.error("[ReportesService] Error calculando reporte de hoteles para evento '{}': {}", eventoId, e.getMessage(), e);
                    esParcial = true;
                }
            }

            List<GrupoBalanceDTO> grupos = Collections.emptyList();
            if (evento.isRequiereGrupos()) {
                try {
                    grupos = asm.ensamblarGrupos(repo.consultarGruposRaw());
                } catch (Exception e) {
                    log.error("[ReportesService] Error calculando reporte de grupos para evento '{}': {}", eventoId, e.getMessage(), e);
                    esParcial = true;
                }
            }

            List<MetodoPagoDTO> metodosPago = Collections.emptyList();
            if (evento.isRequierePagos()) {
                try {
                    metodosPago = asm.ensamblarPagos(repo.consultarPagosRaw());
                } catch (Exception e) {
                    log.error("[ReportesService] Error calculando reporte de pagos para evento '{}': {}", eventoId, e.getMessage(), e);
                    esParcial = true;
                }
            }

            List<DemografiaItemDTO> transportes = Collections.emptyList();
            if (evento.isRequiereViajes()) {
                try {
                    transportes = asm.ensamblarTransportes(repo.consultarTransportesRaw());
                } catch (Exception e) {
                    log.error("[ReportesService] Error calculando reporte de transportes para evento '{}': {}", eventoId, e.getMessage(), e);
                    esParcial = true;
                }
            }

            ReporteModulosDTO modulos = new ReporteModulosDTO(hoteles, grupos, metodosPago, transportes);

            return new DashboardResponse(
                    resumenYEstados.resumen(),
                    resumenYEstados.estados(),
                    registrosPorDia,
                    demografia,
                    camposDinamicos,
                    graficos,
                    modulos,
                    esParcial);
        });

        if (response != null && !Boolean.TRUE.equals(response.parcial())) {
            dashboardCache.put(eventoId, response);
            dashboardCaffeine.cleanUp();
        }
        return response;
    }

    public DashboardResumen obtenerResumen(UUID eventoId) {
        DashboardResumen cached = resumenCache.get(eventoId);
        if (cached != null) {
            return cached;
        }

        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        if (evento.getTenantId() == null || evento.getTenantId().isBlank()) {
            return new DashboardResumen(0, 0, 0, 0.0, 0.0);
        }

        DashboardResumen resumen = tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
            DashboardQueryRepository repo = getQueryRepository();
            DashboardAssembler asm = getAssembler();
            Object[] row = repo.consultarResumenYEstadosRaw();
            return asm.ensamblarResumenYEstados(row).resumen();
        });

        if (resumen != null) {
            resumenCache.put(eventoId, resumen);
            resumenCaffeine.cleanUp();
        }
        return resumen != null ? resumen : new DashboardResumen(0, 0, 0, 0.0, 0.0);
    }

    public void inicializarCacheEventoVacio(UUID eventoId, String tenantId) {
        if (eventoId == null) {
            return;
        }

        DashboardResumen resumen = new DashboardResumen(0, 0, 0, 0.0, 0.0);
        DashboardEstados estados = new DashboardEstados(Map.of(), Map.of(), Map.of(), Map.of(), Map.of());
        DashboardDemografia demografia = new DashboardDemografia(List.of(), List.of(), List.of());
        ReporteModulosDTO modulos = new ReporteModulosDTO(List.of(), List.of(), List.of(), List.of());
        DashboardResponse emptyDashboard = new DashboardResponse(
                resumen,
                estados,
                List.of(),
                demografia,
                List.of(),
                List.of(),
                modulos,
                false
        );
        dashboardCache.put(eventoId, emptyDashboard);
        resumenCache.put(eventoId, resumen);
        dashboardCaffeine.cleanUp();
        resumenCaffeine.cleanUp();
        log.info("[ReportesService] Pre-calentamiento de caché exitoso para evento nuevo: {}", eventoId);
    }

    public void invalidarCacheEvento(UUID eventoId) {
        if (eventoId == null) {
            return;
        }
        resumenCache.remove(eventoId);
        dashboardCache.remove(eventoId);
        if (cacheManager != null) {
            org.springframework.cache.Cache dCache = cacheManager.getCache(CacheConfig.DASHBOARD_CACHE);
            if (dCache != null) {
                dCache.evict(eventoId);
            }
            org.springframework.cache.Cache rCache = cacheManager.getCache(CacheConfig.RESUMEN_CACHE);
            if (rCache != null) {
                rCache.evict(eventoId);
            }
        }
    }

    public void invalidarCacheTenant(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return;
        }
        try {
            eventoRepository.findByTenantId(tenantId)
                    .ifPresent(e -> invalidarCacheEvento(e.getId()));
        } catch (Exception e) {
            log.error("[ReportesService] Error invalidando caché para tenantId '{}': {}", tenantId, e.getMessage(), e);
        }
    }
}
