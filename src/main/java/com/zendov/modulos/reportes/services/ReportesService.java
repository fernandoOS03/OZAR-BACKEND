package com.zendov.modulos.reportes.services;

import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.reportes.dtos.DashboardDemografia;
import com.zendov.modulos.reportes.dtos.DashboardEstados;
import com.zendov.modulos.reportes.dtos.DashboardResumen;
import com.zendov.modulos.reportes.dtos.DashboardResponse;
import com.zendov.modulos.reportes.dtos.DemografiaItemDTO;
import com.zendov.modulos.reportes.dtos.DataPointDTO;
import com.zendov.modulos.reportes.dtos.GraficoDinamicoDTO;
import com.zendov.modulos.reportes.dtos.RegistroPorDiaDTO;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.zendov.modulos.formularios.entities.FormularioCampoEntity;
import com.zendov.modulos.formularios.enums.TipoCampoEnum;
import com.zendov.modulos.formularios.repositories.FormularioCampoRepository;
import com.zendov.modulos.reportes.dtos.CampoAnaliticaDTO;
import com.zendov.modulos.reportes.dtos.GrupoBalanceDTO;
import com.zendov.modulos.reportes.dtos.HotelOcupacionDTO;
import com.zendov.modulos.reportes.dtos.MetodoPagoDTO;
import com.zendov.modulos.reportes.dtos.ReporteModulosDTO;

/**
 * Servicio de reportería y métricas consolidadas (TENANT-02).
 * Ejecuta todas las consultas dentro de transacciones de solo lectura (@Transactional(readOnly = true))
 * utilizando el contexto del tenant provisto por TenantRunner / SchemaMultiTenantConnectionProvider,
 * sin contaminar el pool de conexiones de HikariCP con comandos SET de sesión.
 */
@Slf4j
@Service
@Transactional(readOnly = true)
public class ReportesService {

    private static final Pattern LLAVE_PATTERN = Pattern.compile("^[a-zA-Z0-9_\\-]{1,100}$");

    private final EventoRepository eventoRepository;
    private final FormularioCampoRepository formularioCampoRepository;
    private final TenantRunner tenantRunner;

    @org.springframework.beans.factory.annotation.Autowired
    public ReportesService(EventoRepository eventoRepository,
            FormularioCampoRepository formularioCampoRepository,
            TenantRunner tenantRunner) {
        this.eventoRepository = eventoRepository;
        this.formularioCampoRepository = formularioCampoRepository;
        this.tenantRunner = tenantRunner;
    }

    public ReportesService(EventoRepository eventoRepository,
            FormularioCampoRepository formularioCampoRepository,
            TenantRunner tenantRunner,
            com.zendov.core.multitenancy.TenantMigrationService tenantMigrationService) {
        this(eventoRepository, formularioCampoRepository, tenantRunner);
    }

    @PersistenceContext
    private EntityManager entityManager;

    private static final long RESUMEN_CACHE_TTL_MILLIS = 60_000L;
    private static final int MAX_CACHE_ENTRIES = 200;

    private static <K, V> Map<K, V> createBoundedLruCache(int maxSize) {
        return java.util.Collections.synchronizedMap(new LinkedHashMap<K, V>(maxSize, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > maxSize;
            }
        });
    }

    private final Map<UUID, CacheEntry> resumenCache = createBoundedLruCache(MAX_CACHE_ENTRIES);
    private final Map<UUID, DashboardCacheEntry> dashboardCache = createBoundedLruCache(MAX_CACHE_ENTRIES);

    private record CacheEntry(DashboardResumen value, long expiresAt) {
    }

    private record DashboardCacheEntry(DashboardResponse value, long expiresAt) {
    }

    @Transactional(readOnly = true)
    public DashboardResponse obtenerDashboard(UUID eventoId) {
        long now = System.currentTimeMillis();
        DashboardCacheEntry cachedDashboard = dashboardCache.get(eventoId);
        if (cachedDashboard != null && cachedDashboard.expiresAt() > now) {
            return cachedDashboard.value();
        }

        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        DashboardResponse response = tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
            ResumenYEstados resumenYEstados = agregarResumenYEstados();
            DashboardResumen resumen = resumenYEstados.resumen();
            DashboardEstados estados = resumenYEstados.estados();
            List<RegistroPorDiaDTO> registrosPorDia = agregarRegistrosPorDia();

            List<FormularioCampoEntity> campos = formularioCampoRepository.findAllByOrderByOrdenAsc();
            PrecalculoAnaliticaDTO precalculo = precalcularDataPoints(campos);
            Map<String, List<DataPointDTO>> cachedDataPoints = precalculo.dataPoints();
            Map<String, Long> totalParticipantesPorLlave = precalculo.totalParticipantesPorLlave();

            DashboardDemografia demografia = agregarDemografia(cachedDataPoints);
            List<CampoAnaliticaDTO> camposDinamicos = agregarCamposDinamicos(campos, cachedDataPoints);
            List<GraficoDinamicoDTO> graficos = agregarGraficosDinamicos(campos, cachedDataPoints, totalParticipantesPorLlave);
            ReporteModulosDTO modulos = agregarModulos(evento);

            return new DashboardResponse(resumen, estados, registrosPorDia, demografia, camposDinamicos, graficos,
                    modulos);
        });

        if (response != null) {
            dashboardCache.put(eventoId, new DashboardCacheEntry(response, now + RESUMEN_CACHE_TTL_MILLIS));
        }
        return response;
    }

    @Transactional(readOnly = true)
    public DashboardResumen obtenerResumen(UUID eventoId) {
        long now = System.currentTimeMillis();
        CacheEntry cached = resumenCache.get(eventoId);
        if (cached != null && cached.expiresAt() > now) {
            return cached.value();
        }

        DashboardResumen resumen = calcularResumen(eventoId);
        resumenCache.put(eventoId, new CacheEntry(resumen, now + RESUMEN_CACHE_TTL_MILLIS));
        return resumen;
    }

    public void inicializarCacheEventoVacio(UUID eventoId, String tenantId) {
        if (eventoId == null) {
            return;
        }

        long now = System.currentTimeMillis();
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
                modulos
        );
        dashboardCache.put(eventoId, new DashboardCacheEntry(emptyDashboard, now + RESUMEN_CACHE_TTL_MILLIS));
        resumenCache.put(eventoId, new CacheEntry(resumen, now + RESUMEN_CACHE_TTL_MILLIS));
        log.info("[ReportesService] Pre-calentamiento de caché exitoso para evento nuevo: {}", eventoId);
    }

    public void invalidarCacheEvento(UUID eventoId) {
        if (eventoId == null) {
            return;
        }
        resumenCache.remove(eventoId);
        dashboardCache.remove(eventoId);
    }

    public void invalidarCacheTenant(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return;
        }
        try {
            eventoRepository.findByTenantId(tenantId)
                    .ifPresent(e -> invalidarCacheEvento(e.getId()));
        } catch (Exception e) {
            log.warn("Error invalidando cache para tenantId {}: {}", tenantId, e.getMessage());
        }
    }

    private DashboardResumen calcularResumen(UUID eventoId) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        if (evento.getTenantId() == null || evento.getTenantId().isBlank()) {
            return new DashboardResumen(0, 0, 0, 0.0, 0.0);
        }

        DashboardResumen resumen = tenantRunner.runInTenantContext(evento.getTenantId(), () -> agregarResumen());
        return resumen != null ? resumen : new DashboardResumen(0, 0, 0, 0.0, 0.0);
    }

    private record ResumenYEstados(DashboardResumen resumen, DashboardEstados estados) {
    }

    private ResumenYEstados agregarResumenYEstados() {
        try {
            Query query = entityManager.createNativeQuery(
                    """
                            SELECT
                              CAST(COUNT(*) AS INTEGER) AS total,
                              CAST(COUNT(*) FILTER (WHERE p.estado_general IN ('CONFIRMADO', 'COMPLETADO')) AS INTEGER) AS completados,
                              CAST(COUNT(*) FILTER (WHERE p.estado_general = 'INSCRITO') AS INTEGER) AS pendientes,
                              COALESCE(CAST(SUM(cp.total_abonado) AS DOUBLE PRECISION), 0.0) AS ingresos,
                              CAST(COUNT(*) FILTER (WHERE p.estado_general = 'CONFIRMADO') AS BIGINT) AS gen_confirmado,
                              CAST(COUNT(*) FILTER (WHERE p.estado_general = 'COMPLETADO') AS BIGINT) AS gen_completado,
                              CAST(COUNT(*) FILTER (WHERE p.estado_general = 'INSCRITO') AS BIGINT) AS gen_inscrito,
                              CAST(COUNT(*) FILTER (WHERE p.estado_general = 'CANCELADO') AS BIGINT) AS gen_cancelado,
                              CAST(COUNT(*) FILTER (WHERE p.estado_pago = 'SIN_TARIFA') AS BIGINT) AS pago_sintarifa,
                              CAST(COUNT(*) FILTER (WHERE p.estado_pago = 'PENDIENTE') AS BIGINT) AS pago_pendiente,
                              CAST(COUNT(*) FILTER (WHERE p.estado_pago = 'PARCIAL') AS BIGINT) AS pago_parcial,
                              CAST(COUNT(*) FILTER (WHERE p.estado_pago = 'COMPLETADO') AS BIGINT) AS pago_completado,
                              CAST(COUNT(*) FILTER (WHERE p.estado_pago = 'EXONERADO') AS BIGINT) AS pago_exonerado,
                              CAST(COUNT(*) FILTER (WHERE p.estado_transporte = 'ASIGNADO') AS BIGINT) AS trans_asignado,
                              CAST(COUNT(*) FILTER (WHERE p.estado_transporte = 'PENDIENTE') AS BIGINT) AS trans_pendiente,
                              CAST(COUNT(*) FILTER (WHERE p.estado_transporte = 'CONFIRMADO') AS BIGINT) AS trans_confirmado,
                              CAST(COUNT(*) FILTER (WHERE p.estado_transporte = 'CANCELADO') AS BIGINT) AS trans_cancelado,
                              CAST(COUNT(*) FILTER (WHERE p.estado_transporte = 'NO_REQUERIDO') AS BIGINT) AS trans_norequerido,
                              CAST(COUNT(*) FILTER (WHERE p.estado_grupo = 'ASIGNADO') AS BIGINT) AS grupo_asignado,
                              CAST(COUNT(*) FILTER (WHERE p.estado_grupo = 'SIN_GRUPO') AS BIGINT) AS grupo_singrupo,
                              CAST(COUNT(*) FILTER (WHERE p.estado_hospedaje = 'ASIGNADO') AS BIGINT) AS hosp_asignado,
                              CAST(COUNT(*) FILTER (WHERE p.estado_hospedaje = 'SIN_HABITACION') AS BIGINT) AS hosp_sinhab,
                              CAST(COUNT(*) FILTER (WHERE p.estado_hospedaje = 'NO_REQUERIDO') AS BIGINT) AS hosp_norequerido
                            FROM participantes p
                            LEFT JOIN cuenta_pago cp ON cp.participante_id = p.id
                            WHERE p.deleted_at IS NULL
                            """);

            Object[] row = (Object[]) query.getSingleResult();
            int total = toInt(row[0]);
            int completados = toInt(row[1]);
            int pendientes = toInt(row[2]);
            double ingresos = toDouble(row[3]);
            double tasaConversion = total > 0
                    ? Math.round((double) completados / total * 1000.0) / 10.0
                    : 0.0;

            DashboardResumen resumen = new DashboardResumen(total, completados, pendientes, ingresos, tasaConversion);

            Map<String, Long> general = new LinkedHashMap<>();
            putIfPositive(general, "confirmado", toLong(row[4]));
            putIfPositive(general, "completado", toLong(row[5]));
            putIfPositive(general, "inscrito", toLong(row[6]));
            putIfPositive(general, "cancelado", toLong(row[7]));

            Map<String, Long> pago = new LinkedHashMap<>();
            putIfPositive(pago, "sin_tarifa", toLong(row[8]));
            putIfPositive(pago, "pendiente", toLong(row[9]));
            putIfPositive(pago, "parcial", toLong(row[10]));
            putIfPositive(pago, "completado", toLong(row[11]));
            putIfPositive(pago, "exonerado", toLong(row[12]));

            Map<String, Long> transporte = new LinkedHashMap<>();
            putIfPositive(transporte, "asignado", toLong(row[13]));
            putIfPositive(transporte, "pendiente", toLong(row[14]));
            putIfPositive(transporte, "confirmado", toLong(row[15]));
            putIfPositive(transporte, "cancelado", toLong(row[16]));
            putIfPositive(transporte, "no_requerido", toLong(row[17]));

            Map<String, Long> grupo = new LinkedHashMap<>();
            putIfPositive(grupo, "asignado", toLong(row[18]));
            putIfPositive(grupo, "sin_grupo", toLong(row[19]));

            Map<String, Long> hospedaje = new LinkedHashMap<>();
            putIfPositive(hospedaje, "asignado", toLong(row[20]));
            putIfPositive(hospedaje, "sin_habitacion", toLong(row[21]));
            putIfPositive(hospedaje, "no_requerido", toLong(row[22]));

            return new ResumenYEstados(resumen, new DashboardEstados(general, pago, transporte, grupo, hospedaje));
        } catch (Exception e) {
            log.warn("Error consolidando resumen y estados del evento: {}", e.getMessage());
            return new ResumenYEstados(
                    new DashboardResumen(0, 0, 0, 0.0, 0.0),
                    new DashboardEstados(Map.of(), Map.of(), Map.of(), Map.of(), Map.of())
            );
        }
    }

    private void putIfPositive(Map<String, Long> map, String key, long val) {
        if (val > 0) {
            map.put(key, val);
        }
    }

    private DashboardResumen agregarResumen() {
        return agregarResumenYEstados().resumen();
    }

    @SuppressWarnings("unchecked")
    private List<RegistroPorDiaDTO> agregarRegistrosPorDia() {
        try {
            Query query = entityManager.createNativeQuery(
                    """
                            SELECT CAST(fecha_registro AS DATE) AS fecha, CAST(COUNT(*) AS BIGINT) AS cantidad
                            FROM participantes
                            WHERE deleted_at IS NULL
                            GROUP BY CAST(fecha_registro AS DATE)
                            ORDER BY fecha ASC
                            """);
            List<Object[]> rows = query.getResultList();
            List<RegistroPorDiaDTO> result = new ArrayList<>();
            for (Object[] row : rows) {
                String fecha = row[0] != null ? row[0].toString() : "";
                long cantidad = toLong(row[1]);
                result.add(new RegistroPorDiaDTO(fecha, cantidad));
            }
            return result;
        } catch (Exception e) {
            log.warn("Error obteniendo registros por dia: {}", e.getMessage());
            return List.of();
        }
    }

    @SuppressWarnings("unchecked")
    private DashboardDemografia agregarDemografia(Map<String, List<DataPointDTO>> cachedDataPoints) {
        try {
            List<DemografiaItemDTO> pais = toDemografia(cachedDataPoints.get("pais"));
            List<DemografiaItemDTO> genero = toDemografia(cachedDataPoints.get("genero"));
            List<DemografiaItemDTO> sede = toDemografia(cachedDataPoints.get("sede"));

            if (pais.isEmpty() || genero.isEmpty() || sede.isEmpty()) {
                Query query = entityManager.createNativeQuery(
                        """
                                SELECT sub.cat AS cat, sub.label AS label, CAST(COUNT(*) AS BIGINT) AS val
                                FROM (
                                    SELECT 'pais' AS cat, trim(jsonb_extract_path_text(p.respuestas_dinamicas, 'pais')) AS label FROM participantes p WHERE p.deleted_at IS NULL
                                    UNION ALL
                                    SELECT 'genero' AS cat, trim(jsonb_extract_path_text(p.respuestas_dinamicas, 'genero')) AS label FROM participantes p WHERE p.deleted_at IS NULL
                                    UNION ALL
                                    SELECT 'sede' AS cat, trim(jsonb_extract_path_text(p.respuestas_dinamicas, 'sede')) AS label FROM participantes p WHERE p.deleted_at IS NULL
                                ) sub
                                WHERE sub.label IS NOT NULL AND sub.label <> ''
                                GROUP BY sub.cat, sub.label
                                ORDER BY val DESC
                                """);
                List<Object[]> rows = query.getResultList();
                List<DemografiaItemDTO> qPais = new ArrayList<>();
                List<DemografiaItemDTO> qGenero = new ArrayList<>();
                List<DemografiaItemDTO> qSede = new ArrayList<>();

                for (Object[] row : rows) {
                    String cat = row[0] != null ? row[0].toString() : "";
                    String label = row[1] != null ? formatLabel(row[1].toString()) : "Sin especificar";
                    long val = toLong(row[2]);
                    switch (cat) {
                        case "pais" -> qPais.add(new DemografiaItemDTO(label, val));
                        case "genero" -> qGenero.add(new DemografiaItemDTO(label, val));
                        case "sede" -> qSede.add(new DemografiaItemDTO(label, val));
                    }
                }
                if (pais.isEmpty())
                    pais = qPais;
                if (genero.isEmpty())
                    genero = qGenero;
                if (sede.isEmpty())
                    sede = qSede;
            }

            return new DashboardDemografia(pais, genero, sede);
        } catch (Exception e) {
            log.warn("Error agrupando demografía: {}", e.getMessage());
            return new DashboardDemografia(List.of(), List.of(), List.of());
        }
    }

    private List<DemografiaItemDTO> toDemografia(List<DataPointDTO> dataPoints) {
        if (dataPoints == null || dataPoints.isEmpty())
            return List.of();
        List<DemografiaItemDTO> list = new ArrayList<>();
        for (DataPointDTO dp : dataPoints) {
            list.add(new DemografiaItemDTO(dp.name(), dp.value()));
        }
        return list;
    }

    private record PrecalculoAnaliticaDTO(
            Map<String, List<DataPointDTO>> dataPoints,
            Map<String, Long> totalParticipantesPorLlave) {
    }

    @SuppressWarnings("unchecked")
    private PrecalculoAnaliticaDTO precalcularDataPoints(List<FormularioCampoEntity> campos) {
        if (campos == null || campos.isEmpty()) {
            return new PrecalculoAnaliticaDTO(Collections.emptyMap(), Collections.emptyMap());
        }

        List<String> llavesAnaliticas = new ArrayList<>();
        Set<String> checkboxKeys = new HashSet<>();

        for (FormularioCampoEntity campo : campos) {
            if (campo.getTipo() == null)
                continue;
            String llave = campo.getLlave();
            if (llave == null || llave.isBlank())
                continue;
            if (esCampoIgnorado(llave, campo.getTipo()))
                continue;

            if (esCuantificable(campo.getTipo()) && LLAVE_PATTERN.matcher(llave.trim()).matches()) {
                String clean = llave.trim();
                llavesAnaliticas.add(clean);
                if (campo.getTipo() == TipoCampoEnum.CHECKBOX || campo.getTipo() == TipoCampoEnum.GRID_CHECKBOX) {
                    checkboxKeys.add(clean);
                }
            }
        }

        for (String demogKey : List.of("pais", "genero", "sede")) {
            if (!llavesAnaliticas.contains(demogKey)) {
                llavesAnaliticas.add(demogKey);
            }
        }

        if (llavesAnaliticas.isEmpty()) {
            return new PrecalculoAnaliticaDTO(Collections.emptyMap(), Collections.emptyMap());
        }

        Map<String, Map<String, Long>> acumuladosPorLlave = new HashMap<>();
        Map<String, Long> encuestadosPorLlave = new HashMap<>();

        try {
            Query query = entityManager.createNativeQuery(
                    """
                            SELECT kv.llave, kv.valor, CAST(COUNT(*) AS BIGINT)
                            FROM participantes p
                            CROSS JOIN LATERAL jsonb_each_text(p.respuestas_dinamicas) AS kv(llave, valor)
                            WHERE kv.llave IN (:llavesAnaliticas) AND p.deleted_at IS NULL
                            GROUP BY kv.llave, kv.valor
                            """);
            query.setParameter("llavesAnaliticas", llavesAnaliticas);
            List<Object[]> rows = query.getResultList();

            for (Object[] row : rows) {
                if (row == null || row.length < 3)
                    continue;
                String llave = row[0] != null ? row[0].toString() : null;
                String valor = row[1] != null ? row[1].toString() : null;
                long count = toLong(row[2]);

                if (llave == null || valor == null || valor.trim().isBlank()) {
                    continue;
                }

                String raw = valor.trim();
                if (checkboxKeys.contains(llave)) {
                    encuestadosPorLlave.merge(llave, count, Long::sum);
                    if (raw.startsWith("[") && raw.endsWith("]")) {
                        String inner = raw.substring(1, raw.length() - 1);
                        for (String elem : inner.split(",")) {
                            String clean = elem.trim().replace("\"", "").replace("'", "");
                            if (!clean.isBlank()) {
                                acumuladosPorLlave.computeIfAbsent(llave, k -> new LinkedHashMap<>())
                                        .merge(formatLabel(clean), count, Long::sum);
                            }
                        }
                    } else if (raw.contains(", ")) {
                        for (String elem : raw.split(", ")) {
                            String clean = elem.trim();
                            if (!clean.isBlank()) {
                                acumuladosPorLlave.computeIfAbsent(llave, k -> new LinkedHashMap<>())
                                        .merge(formatLabel(clean), count, Long::sum);
                            }
                        }
                    } else {
                        acumuladosPorLlave.computeIfAbsent(llave, k -> new LinkedHashMap<>())
                                .merge(formatLabel(raw), count, Long::sum);
                    }
                } else {
                    acumuladosPorLlave.computeIfAbsent(llave, k -> new LinkedHashMap<>())
                            .merge(formatLabel(raw), count, Long::sum);
                }
            }
        } catch (Exception e) {
            log.warn("Error precalculando data points agregados: {}", e.getMessage());
            return new PrecalculoAnaliticaDTO(Collections.emptyMap(), Collections.emptyMap());
        }

        Map<String, List<DataPointDTO>> resultado = new HashMap<>();
        for (Map.Entry<String, Map<String, Long>> entry : acumuladosPorLlave.entrySet()) {
            List<DataPointDTO> points = entry.getValue().entrySet().stream()
                    .map(e -> new DataPointDTO(e.getKey(), e.getValue()))
                    .sorted((a, b) -> Long.compare(b.value(), a.value()))
                    .toList();
            resultado.put(entry.getKey(), points);
        }

        return new PrecalculoAnaliticaDTO(resultado, encuestadosPorLlave);
    }

    private List<GraficoDinamicoDTO> agregarGraficosDinamicos(
            List<FormularioCampoEntity> campos,
            Map<String, List<DataPointDTO>> cachedDataPoints,
            Map<String, Long> totalParticipantesPorLlave) {
        List<GraficoDinamicoDTO> graficos = new ArrayList<>();
        for (FormularioCampoEntity campo : campos) {
            String llave = campo.getLlave();
            if (llave == null || llave.isBlank())
                continue;
            TipoCampoEnum tipo = campo.getTipo();
            if (tipo == null || tipo == TipoCampoEnum.DOCUMENTO)
                continue;

            List<DataPointDTO> dataPoints = cachedDataPoints.get(llave);
            if (dataPoints == null || dataPoints.isEmpty())
                continue;

            long totalRespuestas;
            if (campo.getTipo() == TipoCampoEnum.CHECKBOX || campo.getTipo() == TipoCampoEnum.GRID_CHECKBOX) {
                Long precalculado = totalParticipantesPorLlave.get(llave);
                if (precalculado != null && precalculado > 0) {
                    totalRespuestas = precalculado;
                } else {
                    totalRespuestas = dataPoints.stream().mapToLong(DataPointDTO::value).max().orElse(1L);
                }
            } else {
                totalRespuestas = dataPoints.stream().mapToLong(DataPointDTO::value).sum();
            }
            String chartType = (campo.getTipo() == TipoCampoEnum.CHECKBOX ||
                    campo.getTipo() == TipoCampoEnum.GRID_CHECKBOX ||
                    dataPoints.size() > 5)
                            ? "BAR"
                            : "PIE";

            String titulo = (campo.getEtiqueta() != null && !campo.getEtiqueta().isBlank())
                    ? campo.getEtiqueta()
                    : llave;

            graficos.add(new GraficoDinamicoDTO(
                    llave,
                    titulo,
                    chartType,
                    tipo.name(),
                    totalRespuestas,
                    dataPoints));
        }
        return graficos;
    }

    private boolean esCampoIgnorado(String llave, TipoCampoEnum tipo) {
        if (tipo == TipoCampoEnum.TEXT || tipo == TipoCampoEnum.PARAGRAPH || tipo == TipoCampoEnum.EMAIL ||
                tipo == TipoCampoEnum.TEL || tipo == TipoCampoEnum.FILE || tipo == TipoCampoEnum.DATE ||
                tipo == TipoCampoEnum.TIME || tipo == TipoCampoEnum.DATETIME || tipo == TipoCampoEnum.DATE_RANGE) {
            return true;
        }
        String l = llave.toLowerCase().trim();
        return l.equals("nombres") || l.equals("apellidos") || l.equals("email") || l.equals("telefono")
                || l.equals("codigoviaje");
    }

    private boolean esCuantificable(TipoCampoEnum tipo) {
        return tipo == TipoCampoEnum.SELECT ||
                tipo == TipoCampoEnum.RADIO ||
                tipo == TipoCampoEnum.CHECKBOX ||
                tipo == TipoCampoEnum.SCALE ||
                tipo == TipoCampoEnum.GRID_RADIO ||
                tipo == TipoCampoEnum.GRID_CHECKBOX ||
                tipo == TipoCampoEnum.NUMBER;
    }

    private long contarParticipantesConRespuesta(String llave) {
        if (llave == null || !LLAVE_PATTERN.matcher(llave.trim()).matches()) {
            return 0L;
        }
        try {
            Query q = entityManager.createNativeQuery(
                    "SELECT COUNT(DISTINCT p.id) FROM participantes p WHERE p.deleted_at IS NULL AND jsonb_extract_path_text(p.respuestas_dinamicas, :llave) IS NOT NULL AND jsonb_extract_path_text(p.respuestas_dinamicas, :llave) <> ''"
            );
            q.setParameter("llave", llave.trim());
            Object res = q.getSingleResult();
            return toLong(res);
        } catch (Exception e) {
            log.warn("Error contando participantes únicos para checkbox llave {}: {}", llave, e.getMessage());
            return 0L;
        }
    }

    @SuppressWarnings("unchecked")
    private List<DataPointDTO> agruparGenericoDataPoints(String campo) {
        if (campo == null || !LLAVE_PATTERN.matcher(campo.trim()).matches()) {
            log.warn("Llave de campo inválida para analítica (omitida de forma segura): {}", campo);
            return List.of();
        }
        try {
            Query query = entityManager.createNativeQuery(
                    """
                            SELECT sub.label AS label, CAST(COUNT(*) AS BIGINT) AS value
                            FROM (
                                SELECT trim(jsonb_extract_path_text(p.respuestas_dinamicas, :llave)) AS label
                                FROM participantes p
                                WHERE p.deleted_at IS NULL
                            ) sub
                            WHERE sub.label IS NOT NULL AND sub.label <> ''
                            GROUP BY sub.label
                            ORDER BY value DESC
                            """);
            query.setParameter("llave", campo.trim());
            List<Object[]> rows = query.getResultList();
            List<DataPointDTO> result = new ArrayList<>();
            for (Object[] row : rows) {
                String rawLabel = row[0] != null ? row[0].toString() : "Sin especificar";
                result.add(new DataPointDTO(formatLabel(rawLabel), toLong(row[1])));
            }
            return result;
        } catch (Exception e) {
            log.warn("Error agrupando data points por campo JSONB (consulta omitida de forma segura): {}", e.getMessage());
            return List.of();
        }
    }

    @SuppressWarnings("unchecked")
    private List<DataPointDTO> agruparCheckboxDataPoints(String campo) {
        if (campo == null || !LLAVE_PATTERN.matcher(campo.trim()).matches()) {
            log.warn("Llave de campo inválida para analítica (omitida de forma segura): {}", campo);
            return List.of();
        }
        try {
            Query query = entityManager.createNativeQuery(
                    """
                            SELECT sub.label AS label, CAST(COUNT(*) AS BIGINT) AS value
                            FROM (
                                SELECT trim(elem) AS label
                                FROM (
                                    SELECT jsonb_extract_path(p.respuestas_dinamicas, :llave) AS campo_json
                                    FROM participantes p
                                    WHERE p.deleted_at IS NULL
                                ) raw_p,
                                LATERAL jsonb_array_elements_text(
                                    CASE
                                        WHEN jsonb_typeof(raw_p.campo_json) = 'array'
                                        THEN raw_p.campo_json
                                        ELSE '[]'::jsonb
                                    END
                                ) AS elem
                            ) sub
                            WHERE sub.label IS NOT NULL AND sub.label <> ''
                            GROUP BY sub.label
                            ORDER BY value DESC
                            """);
            query.setParameter("llave", campo.trim());
            List<Object[]> rows = query.getResultList();
            List<DataPointDTO> result = new ArrayList<>();
            for (Object[] row : rows) {
                String rawLabel = row[0] != null ? row[0].toString() : "";
                if (!rawLabel.isBlank()) {
                    result.add(new DataPointDTO(formatLabel(rawLabel), toLong(row[1])));
                }
            }
            return result;
        } catch (Exception e) {
            log.warn("Error agrupando checkbox data points (consulta omitida de forma segura): {}", e.getMessage());
            return List.of();
        }
    }

    private String formatLabel(String raw) {
        if (raw == null)
            return "Sin especificar";
        String trimmed = raw.trim();
        if (trimmed.equalsIgnoreCase("true") || trimmed.equalsIgnoreCase("si") || trimmed.equalsIgnoreCase("sí"))
            return "Sí";
        if (trimmed.equalsIgnoreCase("false") || trimmed.equalsIgnoreCase("no"))
            return "No";
        return trimmed;
    }

    private List<CampoAnaliticaDTO> agregarCamposDinamicos(List<FormularioCampoEntity> campos,
            Map<String, List<DataPointDTO>> cachedDataPoints) {
        List<CampoAnaliticaDTO> resultado = new ArrayList<>();
        for (FormularioCampoEntity campo : campos) {
            String llave = campo.getLlave();
            List<DataPointDTO> dataPoints = cachedDataPoints.get(llave);
            if (dataPoints == null || dataPoints.isEmpty())
                continue;

            List<DemografiaItemDTO> opciones = toDemografia(dataPoints);
            long total = opciones.stream().mapToLong(DemografiaItemDTO::value).sum();
            resultado.add(new CampoAnaliticaDTO(llave, campo.getEtiqueta(), campo.getTipo().name(), total, opciones));
        }
        return resultado;
    }

    @SuppressWarnings("unchecked")
    private ReporteModulosDTO agregarModulos(EventoEntity evento) {
        List<HotelOcupacionDTO> hoteles = new ArrayList<>();
        if (evento.isRequiereHoteles()) {
            try {
                Query qHoteles = entityManager.createNativeQuery(
                        """
                                SELECT
                                    CAST(h.id AS VARCHAR) AS hotel_id,
                                    h.nombre AS hotel_nombre,
                                    CAST(COUNT(DISTINCT hab.id) AS INTEGER) AS total_habitaciones,
                                    CAST(COALESCE(SUM(hab.capacidad_max), 0) AS INTEGER) AS capacidad_total,
                                    CAST(COALESCE(SUM(p_count.ocupados), 0) AS INTEGER) AS ocupacion_actual
                                FROM hoteles h
                                LEFT JOIN habitaciones hab ON hab.hotel_id = h.id
                                LEFT JOIN (
                                    SELECT habitacion_id, COUNT(*) AS ocupados
                                    FROM participantes
                                    WHERE deleted_at IS NULL AND habitacion_id IS NOT NULL
                                    GROUP BY habitacion_id
                                ) p_count ON p_count.habitacion_id = hab.id
                                GROUP BY h.id, h.nombre
                                ORDER BY h.nombre ASC
                                """);
                List<Object[]> rows = qHoteles.getResultList();
                for (Object[] row : rows) {
                    String id = row[0] != null ? row[0].toString() : "";
                    String nombre = row[1] != null ? row[1].toString() : "Hotel";
                    int habs = toInt(row[2]);
                    int cap = toInt(row[3]);
                    int ocup = toInt(row[4]);
                    double pct = cap > 0 ? Math.round(((double) ocup / cap) * 1000.0) / 10.0 : 0.0;
                    hoteles.add(new HotelOcupacionDTO(id, nombre, habs, cap, ocup, pct));
                }
            } catch (Exception e) {
                log.warn("No se pudo calcular reporte de hoteles: {}", e.getMessage());
            }
        }

        List<GrupoBalanceDTO> grupos = new ArrayList<>();
        if (evento.isRequiereGrupos()) {
            try {
                Query qGrupos = entityManager.createNativeQuery(
                        """
                                SELECT
                                    CAST(g.id AS VARCHAR) AS grupo_id,
                                    g.nombre AS grupo_nombre,
                                    g.genero,
                                    CAST(COUNT(p.id) AS INTEGER) AS total_miembros,
                                    COALESCE(g.capacidad_max, 0) AS capacidad_maxima,
                                    COALESCE(g.edad_minima, 0) AS edad_minima,
                                    COALESCE(g.edad_maxima, 0) AS edad_maxima
                                FROM grupos g
                                LEFT JOIN participantes p ON p.grupo_id = g.id AND p.deleted_at IS NULL
                                GROUP BY g.id, g.nombre, g.genero, g.capacidad_max, g.edad_minima, g.edad_maxima
                                ORDER BY g.nombre ASC
                                """);
                List<Object[]> rows = qGrupos.getResultList();
                for (Object[] row : rows) {
                    String id = row[0] != null ? row[0].toString() : "";
                    String nombre = row[1] != null ? row[1].toString() : "Grupo";
                    String gen = row[2] != null ? row[2].toString() : "MIXTO";
                    int miembros = toInt(row[3]);
                    int cap = toInt(row[4]);
                    int minE = toInt(row[5]);
                    int maxE = toInt(row[6]);
                    grupos.add(new GrupoBalanceDTO(id, nombre, gen, miembros, cap, minE, maxE));
                }
            } catch (Exception e) {
                log.warn("No se pudo calcular reporte de grupos: {}", e.getMessage());
            }
        }

        List<MetodoPagoDTO> metodosPago = new ArrayList<>();
        if (evento.isRequierePagos()) {
            try {
                Query qPagos = entityManager.createNativeQuery(
                        """
                                SELECT
                                    COALESCE(t.codigo_moneda, 'PEN') AS moneda,
                                    CAST(COUNT(*) AS BIGINT) AS cantidad,
                                    CAST(COALESCE(SUM(t.monto), 0.0) AS DOUBLE PRECISION) AS total
                                FROM transacciones t
                                WHERE t.tipo = 'ABONO'
                                GROUP BY COALESCE(t.codigo_moneda, 'PEN')
                                ORDER BY cantidad DESC
                                """);
                List<Object[]> rows = qPagos.getResultList();
                for (Object[] row : rows) {
                    String moneda = row[0] != null ? row[0].toString() : "PEN";
                    long cant = toLong(row[1]);
                    double total = toDouble(row[2]);
                    metodosPago.add(new MetodoPagoDTO(moneda, cant, total));
                }
            } catch (Exception e) {
                log.warn("No se pudo calcular reporte de pagos por moneda: {}", e.getMessage());
            }
        }

        List<DemografiaItemDTO> transportes = new ArrayList<>();
        if (evento.isRequiereViajes()) {
            try {
                Query qTrans = entityManager.createNativeQuery(
                        """
                                SELECT
                                    COALESCE(iv.tipo_transporte, 'SIN_REGISTRAR') AS tipo,
                                    CAST(COUNT(*) AS BIGINT) AS total
                                FROM participantes p
                                LEFT JOIN informacion_viaje iv ON iv.participante_id = p.id
                                WHERE p.deleted_at IS NULL
                                GROUP BY iv.tipo_transporte
                                ORDER BY total DESC
                                """);
                List<Object[]> rows = qTrans.getResultList();
                for (Object[] row : rows) {
                    String tipo = row[0] != null ? row[0].toString() : "SIN_REGISTRAR";
                    long total = toLong(row[1]);
                    transportes.add(new DemografiaItemDTO(tipo, total));
                }
            } catch (Exception e) {
                log.warn("No se pudo calcular reporte de transportes: {}", e.getMessage());
            }
        }

        return new ReporteModulosDTO(hoteles, grupos, metodosPago, transportes);
    }

    private int toInt(Object value) {
        if (value == null)
            return 0;
        if (value instanceof Number n)
            return n.intValue();
        return Integer.parseInt(value.toString());
    }

    private long toLong(Object value) {
        if (value == null)
            return 0L;
        if (value instanceof Number n)
            return n.longValue();
        return Long.parseLong(value.toString());
    }

    private double toDouble(Object value) {
        if (value == null)
            return 0.0;
        if (value instanceof Number n)
            return n.doubleValue();
        return Double.parseDouble(value.toString());
    }
}
