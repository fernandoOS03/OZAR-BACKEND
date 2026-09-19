package com.goodNews.genesis.modulos.reportes.services;

import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.core.multitenancy.TenantContext;
import com.goodNews.genesis.core.multitenancy.TenantRunner;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.reportes.dtos.DashboardDemografia;
import com.goodNews.genesis.modulos.reportes.dtos.DashboardEstados;
import com.goodNews.genesis.modulos.reportes.dtos.DashboardResumen;
import com.goodNews.genesis.modulos.reportes.dtos.DashboardResponse;
import com.goodNews.genesis.modulos.reportes.dtos.DemografiaItemDTO;
import com.goodNews.genesis.modulos.reportes.dtos.RegistroPorDiaDTO;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.goodNews.genesis.modulos.formularios.entities.FormularioCampoEntity;
import com.goodNews.genesis.modulos.formularios.enums.TipoCampoEnum;
import com.goodNews.genesis.modulos.formularios.repositories.FormularioCampoRepository;
import com.goodNews.genesis.modulos.reportes.dtos.CampoAnaliticaDTO;
import com.goodNews.genesis.modulos.reportes.dtos.GrupoBalanceDTO;
import com.goodNews.genesis.modulos.reportes.dtos.HotelOcupacionDTO;
import com.goodNews.genesis.modulos.reportes.dtos.MetodoPagoDTO;
import com.goodNews.genesis.modulos.reportes.dtos.ReporteModulosDTO;

import com.goodNews.genesis.core.multitenancy.TenantMigrationService;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReportesService {

    private final EventoRepository eventoRepository;
    private final FormularioCampoRepository formularioCampoRepository;
    private final TenantRunner tenantRunner;
    private final TenantMigrationService tenantMigrationService;

    @PersistenceContext
    private EntityManager entityManager;

    private static final long RESUMEN_CACHE_TTL_MILLIS = 60_000L;
    private final Map<UUID, CacheEntry> resumenCache = new ConcurrentHashMap<>();

    private record CacheEntry(DashboardResumen value, long expiresAt) {}

    public DashboardResponse obtenerDashboard(UUID eventoId) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        if (evento.getTenantId() != null && !evento.getTenantId().isBlank()) {
            tenantMigrationService.initDatabaseForTenant(evento.getTenantId());
        }

        return tenantRunner.runInTenantContext(evento.getTenantId(), () -> {
            DashboardResumen resumen = agregarResumen();
            DashboardEstados estados = agregarEstados();
            List<RegistroPorDiaDTO> registrosPorDia = agregarRegistrosPorDia();
            DashboardDemografia demografia = agregarDemografia();
            List<CampoAnaliticaDTO> camposDinamicos = agregarCamposDinamicos();
            ReporteModulosDTO modulos = agregarModulos(evento);

            return new DashboardResponse(resumen, estados, registrosPorDia, demografia, camposDinamicos, modulos);
        });
    }

    /**
     * Obtiene únicamente el resumen (KPIs) de un evento, usado por el Overview.
     * Cambia al schema del tenant del evento para ejecutar las consultas.
     */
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

    private DashboardResumen calcularResumen(UUID eventoId) {
        EventoEntity evento = eventoRepository.findById(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));

        if (evento.getTenantId() == null || evento.getTenantId().isBlank()) {
            return new DashboardResumen(0, 0, 0, 0.0, 0.0);
        }

        tenantMigrationService.ensureTenantMigrated(evento.getTenantId());

        DashboardResumen resumen = tenantRunner.runInTenantContext(evento.getTenantId(), () -> agregarResumen());
        return resumen != null ? resumen : new DashboardResumen(0, 0, 0, 0.0, 0.0);
    }

    private void asegurarEsquemaEntityManager() {
        String currentTenant = TenantContext.getCurrentTenant();
        if (currentTenant != null && !currentTenant.isBlank() && !TenantContext.DEFAULT_TENANT.equalsIgnoreCase(currentTenant)) {
            try {
                entityManager.createNativeQuery("SET SCHEMA '" + currentTenant + "'").executeUpdate();
            } catch (Exception e) {
                log.debug("No se pudo forzar el esquema en EntityManager para tenant {}: {}", currentTenant, e.getMessage());
            }
        }
    }

    // ─────────────────────────────────────────────────────────
    //  Resumen (KPI cards)
    // ─────────────────────────────────────────────────────────
    private DashboardResumen agregarResumen() {
        try {
            asegurarEsquemaEntityManager();
            Query query = entityManager.createNativeQuery(
                    """
                    SELECT
                      CAST(COUNT(*) AS INTEGER) AS total,
                      CAST(COUNT(*) FILTER (WHERE estado_general IN ('CONFIRMADO', 'COMPLETADO')) AS INTEGER) AS completados,
                      CAST(COUNT(*) FILTER (WHERE estado_general = 'INSCRITO') AS INTEGER) AS pendientes,
                      COALESCE(CAST(SUM(cp.total_abonado) AS DOUBLE PRECISION), 0.0) AS ingresos
                    FROM participantes p
                    LEFT JOIN cuenta_pago cp ON cp.participante_id = p.id
                    """
            );

            Object[] row = (Object[]) query.getSingleResult();
            int total = toInt(row[0]);
            int completados = toInt(row[1]);
            int pendientes = toInt(row[2]);
            double ingresos = toDouble(row[3]);
            double tasaConversion = total > 0
                    ? Math.round((double) completados / total * 1000.0) / 10.0
                    : 0.0;

            return new DashboardResumen(total, completados, pendientes, ingresos, tasaConversion);
        } catch (Exception e) {
            log.warn("Error calculando resumen del evento: {}", e.getMessage());
            return new DashboardResumen(0, 0, 0, 0.0, 0.0);
        }
    }

    // ─────────────────────────────────────────────────────────
    //  Estados (GROUP BY cada columna enum)
    // ─────────────────────────────────────────────────────────
    private DashboardEstados agregarEstados() {
        try {
            Map<String, Long> estadoGeneral = groupByEnum("estado_general");
            Map<String, Long> estadoPago = groupByEnum("estado_pago");
            Map<String, Long> estadoTransporte = groupByEnum("estado_transporte");
            Map<String, Long> estadoGrupo = groupByEnum("estado_grupo");
            Map<String, Long> estadoHospedaje = groupByEnum("estado_hospedaje");

            return new DashboardEstados(
                    toLowerKeys(estadoGeneral),
                    toLowerKeys(estadoPago),
                    toLowerKeys(estadoTransporte),
                    toLowerKeys(estadoGrupo),
                    toLowerKeys(estadoHospedaje)
            );
        } catch (Exception e) {
            log.warn("Error calculando estados del evento: {}", e.getMessage());
            return new DashboardEstados(Map.of(), Map.of(), Map.of(), Map.of(), Map.of());
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Long> groupByEnum(String columna) {
        try {
            Query query = entityManager.createNativeQuery(
                    "SELECT " + columna + " AS key, COUNT(*) AS value FROM participantes GROUP BY " + columna
            );
            List<Object[]> rows = query.getResultList();
            Map<String, Long> result = new LinkedHashMap<>();
            for (Object[] row : rows) {
                String key = row[0] != null ? row[0].toString() : "DESCONOCIDO";
                long value = toLong(row[1]);
                result.put(key, value);
            }
            return result;
        } catch (Exception e) {
            log.warn("Error agrupando por columna {}: {}", columna, e.getMessage());
            return Map.of();
        }
    }

    // ─────────────────────────────────────────────────────────
    //  Registros por día
    // ─────────────────────────────────────────────────────────
    @SuppressWarnings("unchecked")
    private List<RegistroPorDiaDTO> agregarRegistrosPorDia() {
        try {
            Query query = entityManager.createNativeQuery(
                    """
                    SELECT CAST(fecha_registro AS DATE) AS fecha, CAST(COUNT(*) AS BIGINT) AS cantidad
                    FROM participantes
                    GROUP BY CAST(fecha_registro AS DATE)
                    ORDER BY fecha ASC
                    """
            );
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

    // ─────────────────────────────────────────────────────────
    //  Demografía (JSONB)
    // ─────────────────────────────────────────────────────────
    private DashboardDemografia agregarDemografia() {
        try {
            return new DashboardDemografia(
                    agruparPorCampoJsonb("pais"),
                    agruparPorCampoJsonb("genero"),
                    agruparPorCampoJsonb("sede")
            );
        } catch (Exception e) {
            log.warn("Error agrupando demografía: {}", e.getMessage());
            return new DashboardDemografia(List.of(), List.of(), List.of());
        }
    }

    @SuppressWarnings("unchecked")
    private List<DemografiaItemDTO> agruparPorCampoJsonb(String campo) {
        try {
            Query query = entityManager.createNativeQuery(
                    """
                    SELECT respuestas_dinamicas->>'%s' AS label, CAST(COUNT(*) AS BIGINT) AS value
                    FROM participantes
                    WHERE respuestas_dinamicas->>'%s' IS NOT NULL
                    GROUP BY respuestas_dinamicas->>'%s'
                    ORDER BY value DESC
                    """.formatted(campo, campo, campo)
            );
            List<Object[]> rows = query.getResultList();
            List<DemografiaItemDTO> result = new ArrayList<>();
            for (Object[] row : rows) {
                String label = row[0] != null ? row[0].toString() : "Sin especificar";
                long value = toLong(row[1]);
                result.add(new DemografiaItemDTO(label, value));
            }
            return result;
        } catch (Exception e) {
            log.warn("Error agrupando por campo JSONB {}: {}", campo, e.getMessage());
            return List.of();
        }
    }

    // ─────────────────────────────────────────────────────────
    //  Campos Dinámicos del Formulario (SELECT, RADIO, CHECKBOX, NUMBER)
    // ─────────────────────────────────────────────────────────
    private List<CampoAnaliticaDTO> agregarCamposDinamicos() {
        try {
            List<FormularioCampoEntity> campos = formularioCampoRepository.findAllByOrderByOrdenAsc();
            List<CampoAnaliticaDTO> resultado = new ArrayList<>();

            for (FormularioCampoEntity campo : campos) {
                if (campo.getTipo() == null) continue;
                String llave = campo.getLlave();
                if (llave == null || llave.isBlank()) continue;

                // Ignorar campos puramente textuales libres como nombres/email si ya están en demografía
                if (llave.equals("nombres") || llave.equals("apellidos") || llave.equals("email") || llave.equals("telefono")) {
                    continue;
                }

                String tipoStr = campo.getTipo().name();

                if (campo.getTipo() == TipoCampoEnum.SELECT || campo.getTipo() == TipoCampoEnum.RADIO || campo.getTipo() == TipoCampoEnum.DOCUMENTO) {
                    List<DemografiaItemDTO> opciones = agruparPorCampoJsonb(llave);
                    if (!opciones.isEmpty()) {
                        long total = opciones.stream().mapToLong(DemografiaItemDTO::value).sum();
                        resultado.add(new CampoAnaliticaDTO(llave, campo.getEtiqueta(), tipoStr, total, opciones));
                    }
                } else if (campo.getTipo() == TipoCampoEnum.CHECKBOX) {
                    List<DemografiaItemDTO> opciones = agruparCheckboxJsonb(llave);
                    if (!opciones.isEmpty()) {
                        long total = opciones.stream().mapToLong(DemografiaItemDTO::value).sum();
                        resultado.add(new CampoAnaliticaDTO(llave, campo.getEtiqueta(), tipoStr, total, opciones));
                    }
                } else if (campo.getTipo() == TipoCampoEnum.NUMBER) {
                    List<DemografiaItemDTO> opciones = agruparRangosNumericosJsonb(llave);
                    if (!opciones.isEmpty()) {
                        long total = opciones.stream().mapToLong(DemografiaItemDTO::value).sum();
                        resultado.add(new CampoAnaliticaDTO(llave, campo.getEtiqueta(), tipoStr, total, opciones));
                    }
                }
            }
            return resultado;
        } catch (Exception e) {
            log.warn("Error agregando campos dinámicos para analíticas: {}", e.getMessage());
            return List.of();
        }
    }

    @SuppressWarnings("unchecked")
    private List<DemografiaItemDTO> agruparCheckboxJsonb(String campo) {
        try {
            Query query = entityManager.createNativeQuery(
                """
                SELECT trim(elem) AS label, CAST(COUNT(*) AS BIGINT) AS value
                FROM participantes p,
                LATERAL (
                    SELECT jsonb_array_elements_text(
                        CASE 
                            WHEN jsonb_typeof(p.respuestas_dinamicas->'%s') = 'array' 
                            THEN p.respuestas_dinamicas->'%s'
                            ELSE '[]'::jsonb
                        END
                    ) AS elem
                    UNION ALL
                    SELECT unnest(string_to_array(p.respuestas_dinamicas->>'%s', ', ')) AS elem
                    WHERE jsonb_typeof(p.respuestas_dinamicas->'%s') != 'array' 
                      AND p.respuestas_dinamicas->>'%s' IS NOT NULL
                      AND p.respuestas_dinamicas->>'%s' != ''
                ) sub
                WHERE trim(elem) != ''
                GROUP BY trim(elem)
                ORDER BY value DESC
                """.formatted(campo, campo, campo, campo, campo, campo)
            );
            List<Object[]> rows = query.getResultList();
            List<DemografiaItemDTO> result = new ArrayList<>();
            for (Object[] row : rows) {
                String label = row[0] != null ? row[0].toString() : "";
                long value = toLong(row[1]);
                if (!label.isBlank()) {
                    result.add(new DemografiaItemDTO(label, value));
                }
            }
            return result;
        } catch (Exception e) {
            log.warn("Error agrupando checkbox jsonb para campo {}: {}", campo, e.getMessage());
            return List.of();
        }
    }

    @SuppressWarnings("unchecked")
    private List<DemografiaItemDTO> agruparRangosNumericosJsonb(String campo) {
        try {
            Query query = entityManager.createNativeQuery(
                """
                WITH valores AS (
                    SELECT CAST(NULLIF(regexp_replace(respuestas_dinamicas->>'%s', '[^0-9.]', '', 'g'), '') AS NUMERIC) AS num
                    FROM participantes
                    WHERE respuestas_dinamicas->>'%s' IS NOT NULL
                )
                SELECT
                    CASE
                        WHEN num < 18 THEN 'Menor de 18'
                        WHEN num BETWEEN 18 AND 25 THEN '18 a 25'
                        WHEN num BETWEEN 26 AND 35 THEN '26 a 35'
                        WHEN num BETWEEN 36 AND 50 THEN '36 a 50'
                        WHEN num > 50 THEN 'Mayor de 50'
                        ELSE 'Sin especificar'
                    END AS label,
                    CAST(COUNT(*) AS BIGINT) AS value
                FROM valores
                WHERE num IS NOT NULL
                GROUP BY label
                ORDER BY value DESC
                """.formatted(campo, campo)
            );
            List<Object[]> rows = query.getResultList();
            List<DemografiaItemDTO> result = new ArrayList<>();
            for (Object[] row : rows) {
                String label = row[0] != null ? row[0].toString() : "Sin especificar";
                long value = toLong(row[1]);
                result.add(new DemografiaItemDTO(label, value));
            }
            return result;
        } catch (Exception e) {
            log.warn("Error agrupando numérico jsonb para campo {}: {}", campo, e.getMessage());
            return List.of();
        }
    }

    // ─────────────────────────────────────────────────────────
    //  Módulos del Evento (Hoteles, Grupos, Pagos, Transportes)
    // ─────────────────────────────────────────────────────────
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
                        CAST(COALESCE((
                            SELECT COUNT(*) 
                            FROM participantes p 
                            WHERE p.habitacion_id IN (SELECT id FROM habitaciones WHERE hotel_id = h.id)
                        ), 0) AS INTEGER) AS ocupacion_actual
                    FROM hoteles h
                    LEFT JOIN habitaciones hab ON hab.hotel_id = h.id
                    GROUP BY h.id, h.nombre
                    """
                );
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
                        CAST(COALESCE((SELECT COUNT(*) FROM participantes p WHERE p.grupo_id = g.id), 0) AS INTEGER) AS total_miembros,
                        COALESCE(g.capacidad_maxima, 0) AS capacidad_maxima,
                        COALESCE(g.edad_minima, 0) AS edad_minima,
                        COALESCE(g.edad_maxima, 0) AS edad_maxima
                    FROM grupos g
                    ORDER BY g.nombre ASC
                    """
                );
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
                        COALESCE(cp.metodo_pago, 'OTROS') AS metodo,
                        CAST(COUNT(*) AS BIGINT) AS cantidad,
                        CAST(COALESCE(SUM(cp.total_abonado), 0.0) AS DOUBLE PRECISION) AS total
                    FROM cuenta_pago cp
                    GROUP BY cp.metodo_pago
                    ORDER BY total DESC
                    """
                );
                List<Object[]> rows = qPagos.getResultList();
                for (Object[] row : rows) {
                    String metodo = row[0] != null ? row[0].toString() : "OTROS";
                    long cant = toLong(row[1]);
                    double total = toDouble(row[2]);
                    metodosPago.add(new MetodoPagoDTO(metodo, cant, total));
                }
            } catch (Exception e) {
                log.warn("No se pudo calcular reporte de pagos: {}", e.getMessage());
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
                    GROUP BY iv.tipo_transporte
                    ORDER BY total DESC
                    """
                );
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

    // ─────────────────────────────────────────────────────────
    //  Helpers de conversión
    // ─────────────────────────────────────────────────────────
    private int toInt(Object value) {
        if (value == null) return 0;
        if (value instanceof Number n) return n.intValue();
        return Integer.parseInt(value.toString());
    }

    private long toLong(Object value) {
        if (value == null) return 0L;
        if (value instanceof Number n) return n.longValue();
        return Long.parseLong(value.toString());
    }

    private double toDouble(Object value) {
        if (value == null) return 0.0;
        if (value instanceof Number n) return n.doubleValue();
        return Double.parseDouble(value.toString());
    }

    private Map<String, Long> toLowerKeys(Map<String, Long> original) {
        Map<String, Long> result = new LinkedHashMap<>();
        for (var entry : original.entrySet()) {
            result.put(entry.getKey().toLowerCase(), entry.getValue());
        }
        return result;
    }
}
