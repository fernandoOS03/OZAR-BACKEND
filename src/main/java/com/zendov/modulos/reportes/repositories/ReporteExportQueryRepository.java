package com.zendov.modulos.reportes.repositories;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.modulos.formularios.entities.FormularioCampoEntity;
import com.zendov.modulos.formularios.enums.TipoCampoEnum;
import com.zendov.modulos.reportes.dtos.FiltroReporteRequest;
import com.zendov.modulos.reportes.dtos.OpcionFiltroDTO;
import com.zendov.modulos.reportes.enums.TipoReporteEnum;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Repositorio de consultas nativas en el esquema del tenant para vistas previas
 * y exportación de reportes (PDF, XLSX, XML).
 */
@Repository
public class ReporteExportQueryRepository {

    private static final String SQL_NOMBRES =
            "COALESCE(NULLIF(TRIM(p.respuestas_dinamicas->>'nombres'), ''), "
                    + "NULLIF(TRIM(p.respuestas_dinamicas->>'nombre_s'), ''), "
                    + "NULLIF(TRIM(p.respuestas_dinamicas->>'nombre'), ''))";

    private static final String SQL_APELLIDOS =
            "COALESCE(NULLIF(TRIM(p.respuestas_dinamicas->>'apellidos'), ''), "
                    + "NULLIF(TRIM(p.respuestas_dinamicas->>'apellido'), ''))";

    private static final String SQL_NOMBRE_COMPLETO =
            "NULLIF(TRIM(concat_ws(' ', " + SQL_NOMBRES + ", " + SQL_APELLIDOS + ")), '')";

    private static final String SQL_DOCUMENTO =
            "COALESCE(NULLIF(TRIM(p.respuestas_dinamicas->>'nroDocumento'), ''), "
                    + "NULLIF(TRIM(p.respuestas_dinamicas->>'nro_documento'), ''), "
                    + "NULLIF(TRIM(p.respuestas_dinamicas->>'dni'), ''), "
                    + "NULLIF(TRIM(p.respuestas_dinamicas->>'documento'), ''))";

    private static final String SQL_ES_SIN_TARIFA =
            "(p.categoria_tarifa IS NULL OR (cp.tarifa_estimada IS NULL AND cp.tarifa_congelada IS NULL))";

    private static final ObjectMapper DEFAULT_MAPPER = new ObjectMapper();

    @PersistenceContext
    private EntityManager entityManager;

    private final ObjectMapper objectMapper;

    @Autowired
    public ReporteExportQueryRepository(@Autowired(required = false) ObjectMapper objectMapper) {
        this.objectMapper = objectMapper != null ? objectMapper : DEFAULT_MAPPER;
    }

    public ReporteExportQueryRepository(EntityManager entityManager) {
        this.entityManager = entityManager;
        this.objectMapper = DEFAULT_MAPPER;
    }

    public Map<TipoReporteEnum, Long> contarRegistrosBase(boolean pagosActivo, boolean checkinActivo) {
        String movimientosSubquery = pagosActivo
                ? "(SELECT COUNT(*) FROM transacciones t "
                        + "LEFT JOIN cuenta_pago cp ON cp.id = t.cuenta_pago_id "
                        + "LEFT JOIN participantes p ON p.id = cp.participante_id "
                        + "WHERE p.id IS NULL OR p.deleted_at IS NULL)"
                : "CAST(0 AS BIGINT)";

        String escaneosSubquery = checkinActivo
                ? "(SELECT COUNT(*) FROM escaneos e "
                        + "JOIN participantes p ON p.id = e.participante_id "
                        + "WHERE p.deleted_at IS NULL)"
                : "CAST(0 AS BIGINT)";

        String sql = "SELECT "
                + "(SELECT COUNT(*) FROM participantes p WHERE p.deleted_at IS NULL) AS total_participantes, "
                + movimientosSubquery + " AS total_movimientos, "
                + escaneosSubquery + " AS total_escaneos";

        Object[] row = (Object[]) entityManager.createNativeQuery(sql).getSingleResult();

        long participantes = toLong(row[0]);
        long movimientos = toLong(row[1]);
        long escaneos = toLong(row[2]);

        Map<TipoReporteEnum, Long> counts = new EnumMap<>(TipoReporteEnum.class);
        counts.put(TipoReporteEnum.ASISTENTES, participantes);
        counts.put(TipoReporteEnum.CONSOLIDADO, participantes);
        counts.put(TipoReporteEnum.PAGOS, participantes);
        counts.put(TipoReporteEnum.MOVIMIENTOS, movimientos);
        counts.put(TipoReporteEnum.CHECKIN, escaneos);
        counts.put(TipoReporteEnum.GRUPOS, participantes);
        counts.put(TipoReporteEnum.HOTELES, participantes);
        counts.put(TipoReporteEnum.VIAJES, participantes);
        return counts;
    }

    @SuppressWarnings("unchecked")
    public List<FormularioCampoEntity> listarCamposFormulario() {
        List<Object[]> rows = entityManager.createNativeQuery(
                "SELECT id, llave, etiqueta, tipo, requerido, orden, es_esencial, "
                        + "CAST(reglas_validacion AS TEXT) AS reglas_json "
                        + "FROM campos_formulario "
                        + "ORDER BY orden ASC, etiqueta ASC")
                .getResultList();

        List<FormularioCampoEntity> campos = new ArrayList<>(rows.size());
        for (Object[] r : rows) {
            FormularioCampoEntity campo = new FormularioCampoEntity();
            campo.setId(toUuid(r[0]));
            campo.setLlave(asString(r[1]));
            campo.setEtiqueta(asString(r[2]));

            String tipoStr = asString(r[3]);
            TipoCampoEnum tipoEnum = TipoCampoEnum.TEXT;
            if (tipoStr != null) {
                try {
                    tipoEnum = TipoCampoEnum.valueOf(tipoStr);
                } catch (IllegalArgumentException ignored) {
                    tipoEnum = TipoCampoEnum.TEXT;
                }
            }
            campo.setTipo(tipoEnum);
            campo.setRequerido(r[4] instanceof Boolean b && b);
            campo.setOrden(r[5] instanceof Number n ? n.intValue() : 0);
            campo.setEsEsencial(r[6] instanceof Boolean b && b);

            String reglasJson = asString(r[7]);
            if (reglasJson != null && !reglasJson.isBlank()) {
                try {
                    campo.setReglasValidacion(objectMapper.readTree(reglasJson));
                } catch (Exception ignored) {
                    campo.setReglasValidacion(null);
                }
            }

            campos.add(campo);
        }
        return campos;
    }

    @SuppressWarnings("unchecked")
    public List<OpcionFiltroDTO> listarOpcionesGrupos() {
        List<Object[]> rows = entityManager.createNativeQuery(
                "SELECT id, nombre FROM grupos ORDER BY nombre ASC")
                .getResultList();
        return mapOpciones(rows);
    }

    @SuppressWarnings("unchecked")
    public List<OpcionFiltroDTO> listarOpcionesHoteles() {
        List<Object[]> rows = entityManager.createNativeQuery(
                "SELECT id, nombre FROM hoteles ORDER BY nombre ASC")
                .getResultList();
        return mapOpciones(rows);
    }

    @SuppressWarnings("unchecked")
    public List<OpcionFiltroDTO> listarOpcionesBeneficios() {
        List<Object[]> rows = entityManager.createNativeQuery(
                "SELECT id, nombre FROM beneficios WHERE estado = TRUE ORDER BY orden ASC, nombre ASC")
                .getResultList();
        return mapOpciones(rows);
    }

    // ──────────────────────────────────────────────────────────────────────────
    // 1. ASISTENTES & CONSOLIDADO
    // ──────────────────────────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    public List<Object[]> consultarParticipantes(
            FiltroReporteRequest filtro,
            boolean pagosActivo,
            boolean gruposActivo,
            boolean hotelesActivo,
            boolean checkinActivo,
            boolean viajesActivo,
            Integer offset,
            Integer limit
    ) {
        Map<String, Object> params = new LinkedHashMap<>();
        StringBuilder where = buildWhereParticipantes(
                filtro,
                params,
                pagosActivo,
                gruposActivo,
                hotelesActivo,
                checkinActivo,
                viajesActivo
        );

        StringBuilder select = new StringBuilder()
                .append("SELECT\n")
                .append("  CAST(p.id AS VARCHAR) AS id,\n")
                .append("  p.estado_general AS estado_general,\n")
                .append("  COALESCE(p.fecha_registro, p.created_at) AS fecha_registro,\n")
                .append("  CAST(p.respuestas_dinamicas AS TEXT) AS respuestas_json,\n");

        if (pagosActivo) {
            select.append("  p.categoria_tarifa AS categoria_tarifa,\n")
                    .append("  CASE WHEN ").append(SQL_ES_SIN_TARIFA)
                    .append(" THEN 'SIN_TARIFA' ELSE COALESCE(cp.estado_pago, p.estado_pago) END AS estado_pago,\n")
                    .append("  CASE WHEN ").append(SQL_ES_SIN_TARIFA)
                    .append(" THEN NULL ELSE COALESCE(cp.tarifa_congelada, cp.tarifa_estimada) END AS monto_objetivo,\n")
                    .append("  COALESCE(cp.total_abonado, 0) AS total_abonado,\n")
                    .append("  CASE WHEN ").append(SQL_ES_SIN_TARIFA)
                    .append(" THEN 0 ELSE GREATEST(COALESCE(cp.tarifa_congelada, cp.tarifa_estimada, 0) - COALESCE(cp.total_abonado, 0), 0) END AS saldo_pendiente,\n")
                    .append("  cp.codigo_moneda AS codigo_moneda,\n");
        } else {
            select.append("  CAST(NULL AS VARCHAR) AS categoria_tarifa,\n")
                    .append("  CAST(NULL AS VARCHAR) AS estado_pago,\n")
                    .append("  CAST(NULL AS NUMERIC) AS monto_objetivo,\n")
                    .append("  CAST(NULL AS NUMERIC) AS total_abonado,\n")
                    .append("  CAST(NULL AS NUMERIC) AS saldo_pendiente,\n")
                    .append("  CAST(NULL AS VARCHAR) AS codigo_moneda,\n");
        }

        if (gruposActivo) {
            select.append("  g.nombre AS grupo_nombre,\n")
                    .append("  p.estado_grupo AS estado_grupo,\n");
        } else {
            select.append("  CAST(NULL AS VARCHAR) AS grupo_nombre,\n")
                    .append("  CAST(NULL AS VARCHAR) AS estado_grupo,\n");
        }

        if (hotelesActivo) {
            select.append("  h.nombre AS hotel_nombre,\n")
                    .append("  hab.numero AS habitacion_numero,\n")
                    .append("  p.estado_hospedaje AS estado_hospedaje,\n");
        } else {
            select.append("  CAST(NULL AS VARCHAR) AS hotel_nombre,\n")
                    .append("  CAST(NULL AS VARCHAR) AS habitacion_numero,\n")
                    .append("  CAST(NULL AS VARCHAR) AS estado_hospedaje,\n");
        }

        if (viajesActivo) {
            select.append("  p.codigo_viaje AS codigo_viaje,\n")
                    .append("  iv.tipo_transporte AS tipo_transporte,\n")
                    .append("  p.estado_transporte AS estado_transporte,\n");
        } else {
            select.append("  CAST(NULL AS VARCHAR) AS codigo_viaje,\n")
                    .append("  CAST(NULL AS VARCHAR) AS tipo_transporte,\n")
                    .append("  CAST(NULL AS VARCHAR) AS estado_transporte,\n");
        }

        if (checkinActivo) {
            select.append("  COALESCE(chk.total_escaneos, 0) AS total_escaneos,\n")
                    .append("  chk.ultimo_escaneo AS ultimo_escaneo\n");
        } else {
            select.append("  CAST(NULL AS BIGINT) AS total_escaneos,\n")
                    .append("  CAST(NULL AS TIMESTAMP) AS ultimo_escaneo\n");
        }

        select.append("FROM participantes p\n");
        if (pagosActivo) {
            select.append("LEFT JOIN cuenta_pago cp ON cp.participante_id = p.id\n");
        }
        if (gruposActivo) {
            select.append("LEFT JOIN grupos g ON g.id = p.grupo_id\n");
        }
        if (hotelesActivo) {
            select.append("LEFT JOIN habitaciones hab ON hab.id = p.habitacion_id\n")
                    .append("LEFT JOIN hoteles h ON h.id = hab.hotel_id\n");
        }
        if (viajesActivo) {
            select.append("LEFT JOIN informacion_viaje iv ON iv.participante_id = p.id\n");
        }
        if (checkinActivo) {
            select.append("LEFT JOIN (\n")
                    .append("  SELECT participante_id,\n")
                    .append("         COUNT(*) FILTER (WHERE estado = TRUE) AS total_escaneos,\n")
                    .append("         MAX(fecha_escaneo) FILTER (WHERE estado = TRUE) AS ultimo_escaneo\n")
                    .append("  FROM escaneos\n")
                    .append("  GROUP BY participante_id\n")
                    .append(") chk ON chk.participante_id = p.id\n");
        }

        select.append("WHERE ").append(where).append("\n")
                .append("ORDER BY COALESCE(p.fecha_registro, p.created_at) DESC, p.id ASC");

        return executePagedQuery(select.toString(), params, offset, limit);
    }

    public Object[] resumirParticipantes(
            FiltroReporteRequest filtro,
            boolean pagosActivo,
            boolean gruposActivo,
            boolean hotelesActivo,
            boolean checkinActivo,
            boolean viajesActivo
    ) {
        Map<String, Object> params = new LinkedHashMap<>();
        StringBuilder where = buildWhereParticipantes(
                filtro,
                params,
                pagosActivo,
                gruposActivo,
                hotelesActivo,
                checkinActivo,
                viajesActivo
        );

        String joinPagos = pagosActivo ? "LEFT JOIN cuenta_pago cp ON cp.participante_id = p.id\n" : "";
        String joinViajes = (viajesActivo && filtro != null && filtro.medioTransporte() != null)
                ? "LEFT JOIN informacion_viaje iv ON iv.participante_id = p.id\n"
                : "";

        String sql = "SELECT\n"
                + "  CAST(COUNT(*) AS BIGINT) AS total,\n"
                + "  CAST(COUNT(*) FILTER (WHERE p.estado_general = 'CONFIRMADO') AS BIGINT) AS confirmados,\n"
                + "  CAST(COUNT(*) FILTER (WHERE p.estado_general = 'COMPLETADO') AS BIGINT) AS completados,\n"
                + "  CAST(COUNT(*) FILTER (WHERE p.estado_general = 'INSCRITO') AS BIGINT) AS inscritos\n"
                + "FROM participantes p\n"
                + joinPagos
                + joinViajes
                + "WHERE " + where;

        return executeSingleRow(sql, params);
    }

    // ──────────────────────────────────────────────────────────────────────────
    // 2. PAGOS (Cuentas de cobro)
    // ──────────────────────────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    public List<Object[]> consultarPagos(FiltroReporteRequest filtro, Integer offset, Integer limit) {
        Map<String, Object> params = new LinkedHashMap<>();
        StringBuilder where = buildWherePagos(filtro, params);

        String sql = "SELECT\n"
                + "  " + SQL_NOMBRE_COMPLETO + " AS nombre_completo,\n"
                + "  " + SQL_DOCUMENTO + " AS nro_documento,\n"
                + "  p.categoria_tarifa AS categoria_tarifa,\n"
                + "  CASE WHEN " + SQL_ES_SIN_TARIFA + " THEN 'SIN_TARIFA' ELSE COALESCE(cp.estado_pago, p.estado_pago, 'PENDIENTE') END AS estado_pago,\n"
                + "  COALESCE(cp.codigo_moneda, 'USD') AS codigo_moneda,\n"
                + "  CASE WHEN " + SQL_ES_SIN_TARIFA + " THEN NULL ELSE COALESCE(cp.tarifa_congelada, cp.tarifa_estimada) END AS monto_objetivo,\n"
                + "  COALESCE(cp.total_abonado, 0) AS total_abonado,\n"
                + "  CASE WHEN " + SQL_ES_SIN_TARIFA + " THEN 0 ELSE GREATEST(COALESCE(cp.tarifa_congelada, cp.tarifa_estimada, 0) - COALESCE(cp.total_abonado, 0), 0) END AS saldo_pendiente,\n"
                + "  COALESCE(tx_stats.cantidad_pagos, 0) AS cantidad_pagos,\n"
                + "  tx_stats.ultimo_pago AS ultimo_pago\n"
                + "FROM participantes p\n"
                + "LEFT JOIN cuenta_pago cp ON cp.participante_id = p.id\n"
                + "LEFT JOIN (\n"
                + "  SELECT\n"
                + "    cuenta_pago_id,\n"
                + "    COUNT(*) FILTER (WHERE estado = 'ACTIVA' AND tipo = 'ABONO') AS cantidad_pagos,\n"
                + "    MAX(fecha_registro) FILTER (WHERE estado = 'ACTIVA') AS ultimo_pago\n"
                + "  FROM transacciones\n"
                + "  GROUP BY cuenta_pago_id\n"
                + ") tx_stats ON tx_stats.cuenta_pago_id = cp.id\n"
                + "WHERE " + where + "\n"
                + "ORDER BY " + SQL_NOMBRE_COMPLETO + " ASC NULLS LAST, p.id ASC";

        return executePagedQuery(sql, params, offset, limit);
    }

    public Object[] resumirPagos(FiltroReporteRequest filtro) {
        Map<String, Object> params = new LinkedHashMap<>();
        StringBuilder where = buildWherePagos(filtro, params);

        String sql = "SELECT\n"
                + "  CAST(COUNT(*) AS BIGINT) AS total,\n"
                + "  CAST(COUNT(*) FILTER (WHERE " + SQL_ES_SIN_TARIFA + ") AS BIGINT) AS sin_tarifa,\n"
                + "  CAST(COUNT(*) FILTER (WHERE NOT " + SQL_ES_SIN_TARIFA + " AND COALESCE(cp.estado_pago, p.estado_pago) = 'PENDIENTE') AS BIGINT) AS pendientes,\n"
                + "  CAST(COUNT(*) FILTER (WHERE NOT " + SQL_ES_SIN_TARIFA + " AND COALESCE(cp.estado_pago, p.estado_pago) = 'COMPLETADO') AS BIGINT) AS completados\n"
                + "FROM participantes p\n"
                + "LEFT JOIN cuenta_pago cp ON cp.participante_id = p.id\n"
                + "WHERE " + where;

        return executeSingleRow(sql, params);
    }

    @SuppressWarnings("unchecked")
    public List<Object[]> resumirTotalesPagosPorMoneda(FiltroReporteRequest filtro) {
        Map<String, Object> params = new LinkedHashMap<>();
        StringBuilder where = buildWherePagos(filtro, params);

        String sql = "SELECT\n"
                + "  COALESCE(cp.codigo_moneda, 'USD') AS moneda,\n"
                + "  COALESCE(SUM(cp.total_abonado), 0) AS abonado,\n"
                + "  COALESCE(SUM(CASE WHEN " + SQL_ES_SIN_TARIFA
                + " THEN 0 ELSE GREATEST(COALESCE(cp.tarifa_congelada, cp.tarifa_estimada, 0) - COALESCE(cp.total_abonado, 0), 0) END), 0) AS saldo\n"
                + "FROM participantes p\n"
                + "LEFT JOIN cuenta_pago cp ON cp.participante_id = p.id\n"
                + "WHERE " + where + "\n"
                + "  AND NOT " + SQL_ES_SIN_TARIFA + "\n"
                + "GROUP BY COALESCE(cp.codigo_moneda, 'USD')\n"
                + "ORDER BY moneda ASC";

        return executePagedQuery(sql, params, null, null);
    }

    // ──────────────────────────────────────────────────────────────────────────
    // 3. MOVIMIENTOS (Transacciones / Arqueo)
    // ──────────────────────────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    public List<Object[]> consultarMovimientos(FiltroReporteRequest filtro, Integer offset, Integer limit) {
        Map<String, Object> params = new LinkedHashMap<>();
        StringBuilder where = buildWhereMovimientos(filtro, params);

        String sql = "SELECT\n"
                + "  t.fecha_registro AS fecha_registro,\n"
                + "  " + SQL_NOMBRE_COMPLETO + " AS nombre_completo,\n"
                + "  " + SQL_DOCUMENTO + " AS nro_documento,\n"
                + "  t.tipo AS tipo,\n"
                + "  t.estado AS estado,\n"
                + "  COALESCE(c.nombre, t.entidad_financiera, t.metodo_pago) AS canal_pago,\n"
                + "  t.metodo_pago AS metodo_pago,\n"
                + "  t.numero_operacion AS numero_operacion,\n"
                + "  t.codigo_moneda AS codigo_moneda,\n"
                + "  t.monto AS monto,\n"
                + "  t.notas AS notas\n"
                + "FROM transacciones t\n"
                + "LEFT JOIN cuenta_pago cp ON cp.id = t.cuenta_pago_id\n"
                + "LEFT JOIN participantes p ON p.id = cp.participante_id\n"
                + "LEFT JOIN canal_pago c ON c.id = t.canal_pago_id\n"
                + "WHERE " + where + "\n"
                + "ORDER BY t.fecha_registro DESC, t.id ASC";

        return executePagedQuery(sql, params, offset, limit);
    }

    public Object[] resumirMovimientos(FiltroReporteRequest filtro) {
        Map<String, Object> params = new LinkedHashMap<>();
        StringBuilder where = buildWhereMovimientos(filtro, params);

        String sql = "SELECT\n"
                + "  CAST(COUNT(*) AS BIGINT) AS total,\n"
                + "  CAST(COUNT(*) FILTER (WHERE t.estado = 'ACTIVA') AS BIGINT) AS activas,\n"
                + "  CAST(COUNT(*) FILTER (WHERE t.estado = 'ANULADA') AS BIGINT) AS anuladas\n"
                + "FROM transacciones t\n"
                + "LEFT JOIN cuenta_pago cp ON cp.id = t.cuenta_pago_id\n"
                + "LEFT JOIN participantes p ON p.id = cp.participante_id\n"
                + "LEFT JOIN canal_pago c ON c.id = t.canal_pago_id\n"
                + "WHERE " + where;

        return executeSingleRow(sql, params);
    }

    @SuppressWarnings("unchecked")
    public List<Object[]> resumirMontoMovimientosPorMoneda(FiltroReporteRequest filtro) {
        Map<String, Object> params = new LinkedHashMap<>();
        StringBuilder where = buildWhereMovimientos(filtro, params);

        String sql = "SELECT\n"
                + "  t.codigo_moneda AS moneda,\n"
                + "  COALESCE(SUM(CASE WHEN t.tipo = 'DEVOLUCION' THEN -t.monto ELSE t.monto END), 0) AS neto\n"
                + "FROM transacciones t\n"
                + "LEFT JOIN cuenta_pago cp ON cp.id = t.cuenta_pago_id\n"
                + "LEFT JOIN participantes p ON p.id = cp.participante_id\n"
                + "LEFT JOIN canal_pago c ON c.id = t.canal_pago_id\n"
                + "WHERE " + where + "\n"
                + "  AND t.estado = 'ACTIVA'\n"
                + "GROUP BY t.codigo_moneda\n"
                + "ORDER BY moneda ASC";

        return executePagedQuery(sql, params, null, null);
    }

    // ──────────────────────────────────────────────────────────────────────────
    // 4. CHECK-IN / ESCANEOS
    // ──────────────────────────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    public List<Object[]> consultarCheckin(FiltroReporteRequest filtro, Integer offset, Integer limit) {
        Map<String, Object> params = new LinkedHashMap<>();
        StringBuilder where = buildWhereCheckin(filtro, params);

        String sql = "SELECT\n"
                + "  e.fecha_escaneo AS fecha_escaneo,\n"
                + "  " + SQL_NOMBRE_COMPLETO + " AS nombre_completo,\n"
                + "  " + SQL_DOCUMENTO + " AS nro_documento,\n"
                + "  b.nombre AS beneficio_nombre,\n"
                + "  CASE WHEN e.estado THEN 'VALIDO' ELSE 'ANULADO' END AS estado_escaneo,\n"
                + "  s.nombre_completo AS staff_nombre,\n"
                + "  e.device_id AS device_id\n"
                + "FROM escaneos e\n"
                + "JOIN participantes p ON p.id = e.participante_id\n"
                + "JOIN beneficios b ON b.id = e.beneficio_id\n"
                + "LEFT JOIN public.staff s ON s.id = e.staff_id\n"
                + "WHERE " + where + "\n"
                + "ORDER BY e.fecha_escaneo DESC, e.id ASC";

        return executePagedQuery(sql, params, offset, limit);
    }

    public Object[] resumirCheckin(FiltroReporteRequest filtro) {
        Map<String, Object> params = new LinkedHashMap<>();
        StringBuilder where = buildWhereCheckin(filtro, params);

        String sql = "SELECT\n"
                + "  CAST(COUNT(*) AS BIGINT) AS total,\n"
                + "  CAST(COUNT(*) FILTER (WHERE e.estado = TRUE) AS BIGINT) AS validos,\n"
                + "  CAST(COUNT(DISTINCT e.beneficio_id) AS BIGINT) AS beneficios,\n"
                + "  CAST(COUNT(DISTINCT e.participante_id) AS BIGINT) AS participantes_unicos\n"
                + "FROM escaneos e\n"
                + "JOIN participantes p ON p.id = e.participante_id\n"
                + "WHERE " + where;

        return executeSingleRow(sql, params);
    }

    // ──────────────────────────────────────────────────────────────────────────
    // 5. GRUPOS
    // ──────────────────────────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    public List<Object[]> consultarGrupos(FiltroReporteRequest filtro, Integer offset, Integer limit) {
        Map<String, Object> params = new LinkedHashMap<>();
        StringBuilder where = buildWhereParticipantes(filtro, params, false, true, false, false, false);

        String sql = "SELECT\n"
                + "  " + SQL_NOMBRE_COMPLETO + " AS nombre_completo,\n"
                + "  " + SQL_DOCUMENTO + " AS nro_documento,\n"
                + "  p.estado_grupo AS estado_grupo,\n"
                + "  g.nombre AS grupo_nombre,\n"
                + "  NULLIF(TRIM(concat_ws(' ',\n"
                + "    COALESCE(NULLIF(TRIM(m.respuestas_dinamicas->>'nombres'), ''), NULLIF(TRIM(m.respuestas_dinamicas->>'nombre_s'), ''), NULLIF(TRIM(m.respuestas_dinamicas->>'nombre'), '')),\n"
                + "    COALESCE(NULLIF(TRIM(m.respuestas_dinamicas->>'apellidos'), ''), NULLIF(TRIM(m.respuestas_dinamicas->>'apellido'), ''))\n"
                + "  )), '') AS maestro_nombre,\n"
                + "  g.genero AS grupo_genero,\n"
                + "  CASE WHEN g.id IS NOT NULL THEN CONCAT(g.edad_minima, ' - ', g.edad_maxima) ELSE NULL END AS rango_edad,\n"
                + "  g.capacidad_max AS capacidad_max\n"
                + "FROM participantes p\n"
                + "LEFT JOIN grupos g ON g.id = p.grupo_id\n"
                + "LEFT JOIN participantes m ON m.id = g.maestro_id AND m.deleted_at IS NULL\n"
                + "WHERE " + where + "\n"
                + "ORDER BY g.nombre ASC NULLS LAST, " + SQL_NOMBRE_COMPLETO + " ASC NULLS LAST, p.id ASC";

        return executePagedQuery(sql, params, offset, limit);
    }

    public Object[] resumirGrupos(FiltroReporteRequest filtro) {
        Map<String, Object> params = new LinkedHashMap<>();
        StringBuilder where = buildWhereParticipantes(filtro, params, false, true, false, false, false);

        String sql = "SELECT\n"
                + "  CAST(COUNT(*) AS BIGINT) AS total,\n"
                + "  CAST(COUNT(*) FILTER (WHERE p.grupo_id IS NOT NULL) AS BIGINT) AS asignados,\n"
                + "  CAST(COUNT(*) FILTER (WHERE p.grupo_id IS NULL) AS BIGINT) AS sin_grupo,\n"
                + "  CAST(COUNT(DISTINCT p.grupo_id) AS BIGINT) AS grupos_distintos\n"
                + "FROM participantes p\n"
                + "WHERE " + where;

        return executeSingleRow(sql, params);
    }

    // ──────────────────────────────────────────────────────────────────────────
    // 6. HOTELES
    // ──────────────────────────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    public List<Object[]> consultarHoteles(FiltroReporteRequest filtro, Integer offset, Integer limit) {
        Map<String, Object> params = new LinkedHashMap<>();
        StringBuilder where = buildWhereParticipantes(filtro, params, false, false, true, false, false);

        String sql = "SELECT\n"
                + "  " + SQL_NOMBRE_COMPLETO + " AS nombre_completo,\n"
                + "  " + SQL_DOCUMENTO + " AS nro_documento,\n"
                + "  p.estado_hospedaje AS estado_hospedaje,\n"
                + "  h.nombre AS hotel_nombre,\n"
                + "  h.direccion AS hotel_direccion,\n"
                + "  hab.numero AS habitacion_numero,\n"
                + "  hab.tipo AS habitacion_tipo,\n"
                + "  hab.capacidad_max AS capacidad_max\n"
                + "FROM participantes p\n"
                + "LEFT JOIN habitaciones hab ON hab.id = p.habitacion_id\n"
                + "LEFT JOIN hoteles h ON h.id = hab.hotel_id\n"
                + "WHERE " + where + "\n"
                + "ORDER BY h.nombre ASC NULLS LAST, hab.numero ASC NULLS LAST, " + SQL_NOMBRE_COMPLETO + " ASC NULLS LAST, p.id ASC";

        return executePagedQuery(sql, params, offset, limit);
    }

    public Object[] resumirHoteles(FiltroReporteRequest filtro) {
        Map<String, Object> params = new LinkedHashMap<>();
        StringBuilder where = buildWhereParticipantes(filtro, params, false, false, true, false, false);

        String sql = "SELECT\n"
                + "  CAST(COUNT(*) AS BIGINT) AS total,\n"
                + "  CAST(COUNT(*) FILTER (WHERE p.habitacion_id IS NOT NULL) AS BIGINT) AS asignados,\n"
                + "  CAST(COUNT(*) FILTER (WHERE p.habitacion_id IS NULL) AS BIGINT) AS sin_habitacion,\n"
                + "  CAST(COUNT(DISTINCT h.id) AS BIGINT) AS hoteles_distintos\n"
                + "FROM participantes p\n"
                + "LEFT JOIN habitaciones hab ON hab.id = p.habitacion_id\n"
                + "LEFT JOIN hoteles h ON h.id = hab.hotel_id\n"
                + "WHERE " + where;

        return executeSingleRow(sql, params);
    }

    // ──────────────────────────────────────────────────────────────────────────
    // 7. VIAJES
    // ──────────────────────────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    public List<Object[]> consultarViajes(FiltroReporteRequest filtro, Integer offset, Integer limit) {
        Map<String, Object> params = new LinkedHashMap<>();
        StringBuilder where = buildWhereViajes(filtro, params);

        String sql = "SELECT\n"
                + "  " + SQL_NOMBRE_COMPLETO + " AS nombre_completo,\n"
                + "  " + SQL_DOCUMENTO + " AS nro_documento,\n"
                + "  p.codigo_viaje AS codigo_viaje,\n"
                + "  p.estado_transporte AS estado_transporte,\n"
                + "  iv.tipo_transporte AS tipo_transporte,\n"
                + "  iv.empresa_transporte AS empresa_transporte,\n"
                + "  iv.nro_vuelo AS nro_vuelo,\n"
                + "  iv.lugar_llegada AS lugar_llegada,\n"
                + "  iv.fecha_llegada AS fecha_llegada,\n"
                + "  iv.fecha_ida AS fecha_ida\n"
                + "FROM participantes p\n"
                + "LEFT JOIN informacion_viaje iv ON iv.participante_id = p.id\n"
                + "WHERE " + where + "\n"
                + "ORDER BY iv.fecha_llegada ASC NULLS LAST, " + SQL_NOMBRE_COMPLETO + " ASC NULLS LAST, p.id ASC";

        return executePagedQuery(sql, params, offset, limit);
    }

    public Object[] resumirViajes(FiltroReporteRequest filtro) {
        Map<String, Object> params = new LinkedHashMap<>();
        StringBuilder where = buildWhereViajes(filtro, params);

        String sql = "SELECT\n"
                + "  CAST(COUNT(*) AS BIGINT) AS total,\n"
                + "  CAST(COUNT(*) FILTER (WHERE iv.tipo_transporte = 'AEREO') AS BIGINT) AS aereo,\n"
                + "  CAST(COUNT(*) FILTER (WHERE iv.tipo_transporte = 'TERRESTRE') AS BIGINT) AS terrestre,\n"
                + "  CAST(COUNT(*) FILTER (WHERE iv.tipo_transporte = 'INDEPENDIENTE') AS BIGINT) AS independiente\n"
                + "FROM participantes p\n"
                + "LEFT JOIN informacion_viaje iv ON iv.participante_id = p.id\n"
                + "WHERE " + where;

        return executeSingleRow(sql, params);
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Constructores de WHERE parametrizados (sin parámetros nulos sin tipo)
    // ──────────────────────────────────────────────────────────────────────────

    private StringBuilder buildWhereParticipantes(
            FiltroReporteRequest filtro,
            Map<String, Object> params,
            boolean incluirPago,
            boolean incluirGrupo,
            boolean incluirHotel,
            boolean incluirCheckin,
            boolean incluirViajes
    ) {
        StringBuilder where = new StringBuilder("p.deleted_at IS NULL");
        if (filtro == null) {
            return where;
        }
        agregarFiltroBusquedaParticipante(where, params, filtro.search());

        if (filtro.estadosGenerales() != null && !filtro.estadosGenerales().isEmpty()) {
            List<String> estados = filtro.estadosGenerales().stream()
                    .filter(e -> e != null)
                    .map(Enum::name)
                    .distinct()
                    .toList();
            if (!estados.isEmpty()) {
                where.append(" AND p.estado_general IN (:estadosGenerales)");
                params.put("estadosGenerales", estados);
            }
        }
        if (incluirPago) {
            agregarFiltroEstadoPago(where, params, filtro);
        }
        if (incluirGrupo) {
            if (Boolean.TRUE.equals(filtro.sinGrupo())) {
                where.append(" AND p.grupo_id IS NULL");
            } else if (filtro.grupoId() != null) {
                where.append(" AND p.grupo_id = :grupoId");
                params.put("grupoId", filtro.grupoId());
            }
        }
        if (incluirHotel) {
            if (Boolean.TRUE.equals(filtro.sinHabitacion())) {
                where.append(" AND p.habitacion_id IS NULL");
            } else if (filtro.hotelId() != null) {
                where.append(" AND p.habitacion_id IN (SELECT hab_f.id FROM habitaciones hab_f WHERE hab_f.hotel_id = :hotelId)");
                params.put("hotelId", filtro.hotelId());
            }
        }
        if (incluirCheckin && filtro.beneficioId() != null) {
            where.append(" AND EXISTS (SELECT 1 FROM escaneos esc_f WHERE esc_f.participante_id = p.id AND esc_f.beneficio_id = :beneficioId AND esc_f.estado = TRUE)");
            params.put("beneficioId", filtro.beneficioId());
        }
        if (incluirViajes && filtro.medioTransporte() != null) {
            where.append(" AND iv.tipo_transporte = :medioTransporte");
            params.put("medioTransporte", filtro.medioTransporte().name());
        }
        agregarFiltroFechas(where, params, "COALESCE(p.fecha_registro, p.created_at)", filtro);
        return where;
    }

    private StringBuilder buildWherePagos(FiltroReporteRequest filtro, Map<String, Object> params) {
        StringBuilder where = new StringBuilder("p.deleted_at IS NULL");
        if (filtro == null) {
            return where;
        }
        agregarFiltroBusquedaParticipante(where, params, filtro.search());
        agregarFiltroEstadoPago(where, params, filtro);
        agregarFiltroFechas(where, params, "COALESCE(p.fecha_registro, p.created_at)", filtro);
        return where;
    }

    private StringBuilder buildWhereMovimientos(FiltroReporteRequest filtro, Map<String, Object> params) {
        StringBuilder where = new StringBuilder("(p.id IS NULL OR p.deleted_at IS NULL)");
        if (filtro == null) {
            return where;
        }
        if (filtro.search() != null && !filtro.search().isBlank()) {
            where.append(" AND (")
                    .append("LOWER(COALESCE(t.numero_operacion, '')) LIKE LOWER(CONCAT('%', :search, '%'))")
                    .append(" OR LOWER(COALESCE(c.nombre, t.entidad_financiera, '')) LIKE LOWER(CONCAT('%', :search, '%'))")
                    .append(" OR LOWER(COALESCE(CAST(p.respuestas_dinamicas AS TEXT), '')) LIKE LOWER(CONCAT('%', :search, '%'))")
                    .append(")");
            params.put("search", filtro.search().trim());
        }
        if (filtro.tipoTransaccion() != null) {
            where.append(" AND t.tipo = :tipoTransaccion");
            params.put("tipoTransaccion", filtro.tipoTransaccion().name());
        }
        if (filtro.estadoTransaccion() != null) {
            where.append(" AND t.estado = :estadoTransaccion");
            params.put("estadoTransaccion", filtro.estadoTransaccion().name());
        }
        agregarFiltroFechas(where, params, "t.fecha_registro", filtro);
        return where;
    }

    private StringBuilder buildWhereCheckin(FiltroReporteRequest filtro, Map<String, Object> params) {
        StringBuilder where = new StringBuilder("p.deleted_at IS NULL");
        if (filtro == null) {
            return where;
        }
        agregarFiltroBusquedaParticipante(where, params, filtro.search());
        if (filtro.beneficioId() != null) {
            where.append(" AND e.beneficio_id = :beneficioId");
            params.put("beneficioId", filtro.beneficioId());
        }
        agregarFiltroFechas(where, params, "e.fecha_escaneo", filtro);
        return where;
    }

    private StringBuilder buildWhereViajes(FiltroReporteRequest filtro, Map<String, Object> params) {
        StringBuilder where = new StringBuilder("p.deleted_at IS NULL");
        if (filtro == null) {
            return where;
        }
        if (filtro.search() != null && !filtro.search().isBlank()) {
            where.append(" AND (")
                    .append("LOWER(COALESCE(p.codigo_viaje, '')) LIKE LOWER(CONCAT('%', :search, '%'))")
                    .append(" OR LOWER(COALESCE(iv.nro_vuelo, '')) LIKE LOWER(CONCAT('%', :search, '%'))")
                    .append(" OR LOWER(COALESCE(iv.empresa_transporte, '')) LIKE LOWER(CONCAT('%', :search, '%'))")
                    .append(" OR LOWER(COALESCE(CAST(p.respuestas_dinamicas AS TEXT), '')) LIKE LOWER(CONCAT('%', :search, '%'))")
                    .append(")");
            params.put("search", filtro.search().trim());
        }
        if (filtro.medioTransporte() != null) {
            where.append(" AND iv.tipo_transporte = :medioTransporte");
            params.put("medioTransporte", filtro.medioTransporte().name());
        }
        agregarFiltroFechas(where, params, "COALESCE(iv.fecha_llegada, p.fecha_registro, p.created_at)", filtro);
        return where;
    }

    private void agregarFiltroBusquedaParticipante(StringBuilder where, Map<String, Object> params, String search) {
        if (search == null || search.isBlank()) {
            return;
        }
        where.append(" AND LOWER(COALESCE(CAST(p.respuestas_dinamicas AS TEXT), '')) LIKE LOWER(CONCAT('%', :search, '%'))");
        params.put("search", search.trim());
    }

    private void agregarFiltroEstadoPago(StringBuilder where, Map<String, Object> params, FiltroReporteRequest filtro) {
        boolean wantSinTarifa = Boolean.TRUE.equals(filtro.sinTarifa());
        List<String> estados = filtro.estadosPago() == null
                ? List.of()
                : filtro.estadosPago().stream()
                        .filter(e -> e != null)
                        .map(Enum::name)
                        .distinct()
                        .toList();

        if (wantSinTarifa && !estados.isEmpty()) {
            where.append(" AND ((").append(SQL_ES_SIN_TARIFA).append(")")
                    .append(" OR (COALESCE(cp.estado_pago, p.estado_pago) IN (:estadosPago)")
                    .append(" AND NOT ").append(SQL_ES_SIN_TARIFA).append("))");
            params.put("estadosPago", estados);
        } else if (wantSinTarifa) {
            where.append(" AND ").append(SQL_ES_SIN_TARIFA);
        } else if (!estados.isEmpty()) {
            where.append(" AND COALESCE(cp.estado_pago, p.estado_pago) IN (:estadosPago)")
                    .append(" AND NOT ").append(SQL_ES_SIN_TARIFA);
            params.put("estadosPago", estados);
        }
    }

    private void agregarFiltroFechas(
            StringBuilder where,
            Map<String, Object> params,
            String columnaFecha,
            FiltroReporteRequest filtro
    ) {
        if (filtro.fechaDesde() != null) {
            where.append(" AND ").append(columnaFecha).append(" >= :fechaDesdeTs");
            params.put("fechaDesdeTs", Timestamp.valueOf(filtro.fechaDesde().atStartOfDay()));
        }
        if (filtro.fechaHasta() != null) {
            where.append(" AND ").append(columnaFecha).append(" < :fechaHastaExclTs");
            params.put("fechaHastaExclTs", Timestamp.valueOf(filtro.fechaHasta().plusDays(1).atStartOfDay()));
        }
    }

    @SuppressWarnings("rawtypes")
    private List executePagedQuery(String sql, Map<String, Object> params, Integer offset, Integer limit) {
        Query query = entityManager.createNativeQuery(sql);
        params.forEach(query::setParameter);
        if (offset != null && offset > 0) {
            query.setFirstResult(offset);
        }
        if (limit != null && limit > 0) {
            query.setMaxResults(limit);
        }
        return query.getResultList();
    }

    private Object[] executeSingleRow(String sql, Map<String, Object> params) {
        Query query = entityManager.createNativeQuery(sql);
        params.forEach(query::setParameter);
        Object result = query.getSingleResult();
        if (result instanceof Object[] arr) {
            return arr;
        }
        return new Object[]{result};
    }

    private List<OpcionFiltroDTO> mapOpciones(List<Object[]> rows) {
        List<OpcionFiltroDTO> list = new ArrayList<>(rows.size());
        for (Object[] r : rows) {
            UUID id = toUuid(r[0]);
            String nombre = asString(r[1]);
            if (id != null && nombre != null) {
                list.add(new OpcionFiltroDTO(id, nombre));
            }
        }
        return list;
    }

    private static long toLong(Object val) {
        return val instanceof Number n ? n.longValue() : 0L;
    }

    private static String asString(Object val) {
        return val != null ? String.valueOf(val) : null;
    }

    private static UUID toUuid(Object val) {
        if (val instanceof UUID u) {
            return u;
        }
        if (val != null) {
            try {
                return UUID.fromString(String.valueOf(val));
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
        return null;
    }
}
