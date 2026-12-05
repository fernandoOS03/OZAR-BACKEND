package com.zendov.modulos.reportes.repositories;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.List;

/**
 * Repositorio especializado para consultas SQL nativas del dashboard analítico (M-18).
 * Aísla las sentencias complejas de agregación, JSONB y reportes en el esquema del tenant.
 * No silencia excepciones de base de datos para garantizar la visibilidad de fallos.
 */
@Slf4j
@Repository
public class DashboardQueryRepository {

    @PersistenceContext
    private EntityManager entityManager;

    public DashboardQueryRepository() {
    }

    public DashboardQueryRepository(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public void setEntityManager(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /**
     * Consulta consolidada de resumen general y conteos por estado.
     */
    public Object[] consultarResumenYEstadosRaw() {
        Query query = entityManager.createNativeQuery(
                """
                        SELECT
                          CAST(COUNT(*) AS INTEGER) AS total,
                          CAST(COUNT(*) FILTER (WHERE p.estado_general IN ('CONFIRMADO', 'COMPLETADO')) AS INTEGER) AS completados,
                          CAST(COUNT(*) FILTER (WHERE p.estado_general = 'INSCRITO') AS INTEGER) AS pendientes,
                          COALESCE(CAST(SUM(cp.total_abonado) AS NUMERIC(19, 2)), 0.00) AS ingresos,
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
                          CAST(COUNT(*) FILTER (WHERE p.estado_hospedaje = 'NO_REQUERIDO') AS BIGINT) AS hosp_norequerido,
                          (
                            SELECT CAST(COUNT(DISTINCT e.participante_id) AS INTEGER)
                            FROM escaneos e
                            INNER JOIN participantes pe ON pe.id = e.participante_id
                            WHERE e.estado = TRUE
                              AND pe.deleted_at IS NULL
                              AND pe.estado_general IN ('CONFIRMADO', 'COMPLETADO')
                          ) AS escaneados
                        FROM participantes p
                        LEFT JOIN cuenta_pago cp ON cp.participante_id = p.id
                        WHERE p.deleted_at IS NULL
                        """);
        if (query == null) {
            return new Object[] { 0L, 0L, 0L, BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP) };
        }
        Object result = query.getSingleResult();
        if (result instanceof Object[] arr) {
            return arr;
        }
        return new Object[] { result };
    }

    /**
     * Agrupación cronológica de inscripciones por fecha.
     */
    @SuppressWarnings("unchecked")
    public List<Object[]> consultarRegistrosPorDiaRaw() {
        Query query = entityManager.createNativeQuery(
                """
                        SELECT CAST(fecha_registro AS DATE) AS fecha, CAST(COUNT(*) AS BIGINT) AS cantidad
                        FROM participantes
                        WHERE deleted_at IS NULL
                        GROUP BY CAST(fecha_registro AS DATE)
                        ORDER BY fecha ASC
                        """);
        if (query == null) {
            return Collections.emptyList();
        }
        return query.getResultList();
    }

    /**
     * Agregación unificada en una sola consulta de todas las respuestas dinámicas JSONB analíticas.
     */
    @SuppressWarnings("unchecked")
    public List<Object[]> consultarDataPointsAgregados(List<String> llavesAnaliticas) {
        if (llavesAnaliticas == null || llavesAnaliticas.isEmpty()) {
            return Collections.emptyList();
        }
        Query query = entityManager.createNativeQuery(
                """
                        SELECT kv.llave, kv.valor, CAST(COUNT(*) AS BIGINT)
                        FROM participantes p
                        CROSS JOIN LATERAL jsonb_each_text(p.respuestas_dinamicas) AS kv(llave, valor)
                        WHERE kv.llave IN (:llavesAnaliticas) AND p.deleted_at IS NULL
                        GROUP BY kv.llave, kv.valor
                        """);
        if (query == null) {
            return Collections.emptyList();
        }
        query.setParameter("llavesAnaliticas", llavesAnaliticas);
        return query.getResultList();
    }

    /**
     * Consulta demográfica estándar de fallback para país, género y sede cuando no están en el formulario dinámico.
     */
    @SuppressWarnings("unchecked")
    public List<Object[]> consultarDemografiaFallbackRaw() {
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
        if (query == null) {
            return Collections.emptyList();
        }
        return query.getResultList();
    }

    /**
     * Métricas del módulo de hoteles.
     */
    @SuppressWarnings("unchecked")
    public List<Object[]> consultarHotelesRaw() {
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
        if (qHoteles == null) {
            return Collections.emptyList();
        }
        return qHoteles.getResultList();
    }

    /**
     * Métricas del módulo de grupos.
     */
    @SuppressWarnings("unchecked")
    public List<Object[]> consultarGruposRaw() {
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
        if (qGrupos == null) {
            return Collections.emptyList();
        }
        return qGrupos.getResultList();
    }

    /**
     * Métricas del módulo de pagos agrupados por moneda.
     */
    @SuppressWarnings("unchecked")
    public List<Object[]> consultarPagosRaw() {
        Query qPagos = entityManager.createNativeQuery(
                """
                        SELECT
                            COALESCE(t.codigo_moneda, 'PEN') AS moneda,
                            CAST(COUNT(*) AS BIGINT) AS cantidad,
                            CAST(COALESCE(SUM(t.monto), 0.00) AS NUMERIC(19, 2)) AS total
                        FROM transacciones t
                        WHERE t.tipo = 'ABONO'
                          AND t.estado = 'ACTIVA'
                        GROUP BY COALESCE(t.codigo_moneda, 'PEN')
                        ORDER BY cantidad DESC
                        """);
        if (qPagos == null) {
            return Collections.emptyList();
        }
        return qPagos.getResultList();
    }

    /**
     * Métricas del módulo de transportes/viajes.
     */
    @SuppressWarnings("unchecked")
    public List<Object[]> consultarTransportesRaw() {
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
        if (qTrans == null) {
            return Collections.emptyList();
        }
        return qTrans.getResultList();
    }
}
