package com.zendov.modulos.reportes.services;

import com.zendov.modulos.formularios.entities.FormularioCampoEntity;
import com.zendov.modulos.formularios.enums.TipoCampoEnum;
import com.zendov.modulos.reportes.dtos.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Ensamblador y transformador de DTOs analíticos para el dashboard (M-18).
 * Contiene la lógica pura de mapeo, parseo de respuestas dinámicas JSONB,
 * agregación de opciones múltiples (checkboxes), y formateo de etiquetas.
 */
@Slf4j
@Component
public class DashboardAssembler {

    private static final Pattern LLAVE_PATTERN = Pattern.compile("^[a-zA-Z0-9_\\-]{1,100}$");

    public record ResumenYEstados(DashboardResumen resumen, DashboardEstados estados) {
    }

    public record PrecalculoAnaliticaDTO(
            Map<String, List<DataPointDTO>> dataPoints,
            Map<String, Long> totalParticipantesPorLlave) {
    }

    public ResumenYEstados ensamblarResumenYEstados(Object[] row) {
        if (row == null || row.length == 0) {
            return new ResumenYEstados(
                    new DashboardResumen(0, 0, 0, BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP), 0.0),
                    new DashboardEstados(Map.of(), Map.of(), Map.of(), Map.of(), Map.of())
            );
        }

        int total = row.length > 0 ? toInt(row[0]) : 0;
        int completados = row.length > 1 ? toInt(row[1]) : 0;
        int pendientes = row.length > 2 ? toInt(row[2]) : 0;
        BigDecimal ingresos = row.length > 3 ? toBigDecimal(row[3]) : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        double tasaConversion = total > 0
                ? Math.round((double) completados / total * 1000.0) / 10.0
                : 0.0;
        int escaneados = row.length > 23 ? toInt(row[23]) : 0;

        DashboardResumen resumen = new DashboardResumen(total, completados, pendientes, ingresos, tasaConversion, escaneados);

        Map<String, Long> general = new LinkedHashMap<>();
        if (row.length > 4) putIfPositive(general, "confirmado", toLong(row[4]));
        if (row.length > 5) putIfPositive(general, "completado", toLong(row[5]));
        if (row.length > 6) putIfPositive(general, "inscrito", toLong(row[6]));
        if (row.length > 7) putIfPositive(general, "cancelado", toLong(row[7]));

        Map<String, Long> pago = new LinkedHashMap<>();
        if (row.length > 8) putIfPositive(pago, "sin_tarifa", toLong(row[8]));
        if (row.length > 9) putIfPositive(pago, "pendiente", toLong(row[9]));
        if (row.length > 10) putIfPositive(pago, "parcial", toLong(row[10]));
        if (row.length > 11) putIfPositive(pago, "completado", toLong(row[11]));
        if (row.length > 12) putIfPositive(pago, "exonerado", toLong(row[12]));

        Map<String, Long> transporte = new LinkedHashMap<>();
        if (row.length > 13) putIfPositive(transporte, "asignado", toLong(row[13]));
        if (row.length > 14) putIfPositive(transporte, "pendiente", toLong(row[14]));
        if (row.length > 15) putIfPositive(transporte, "confirmado", toLong(row[15]));
        if (row.length > 16) putIfPositive(transporte, "cancelado", toLong(row[16]));
        if (row.length > 17) putIfPositive(transporte, "no_requerido", toLong(row[17]));

        Map<String, Long> grupo = new LinkedHashMap<>();
        if (row.length > 18) putIfPositive(grupo, "asignado", toLong(row[18]));
        if (row.length > 19) putIfPositive(grupo, "sin_grupo", toLong(row[19]));

        Map<String, Long> hospedaje = new LinkedHashMap<>();
        if (row.length > 20) putIfPositive(hospedaje, "asignado", toLong(row[20]));
        if (row.length > 21) putIfPositive(hospedaje, "sin_habitacion", toLong(row[21]));
        if (row.length > 22) putIfPositive(hospedaje, "no_requerido", toLong(row[22]));

        return new ResumenYEstados(resumen, new DashboardEstados(general, pago, transporte, grupo, hospedaje));
    }

    public List<RegistroPorDiaDTO> ensamblarRegistrosPorDia(List<Object[]> rows) {
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyList();
        }
        List<RegistroPorDiaDTO> result = new ArrayList<>();
        for (Object[] row : rows) {
            String fecha = row[0] != null ? row[0].toString() : "";
            long cantidad = toLong(row[1]);
            result.add(new RegistroPorDiaDTO(fecha, cantidad));
        }
        return result;
    }

    public List<String> extraerLlavesAnaliticas(List<FormularioCampoEntity> campos) {
        if (campos == null || campos.isEmpty()) {
            return List.of("pais", "genero", "sede");
        }
        List<String> llaves = new ArrayList<>();
        for (FormularioCampoEntity campo : campos) {
            if (campo.getTipo() == null) continue;
            String llave = campo.getLlave();
            if (llave == null || llave.isBlank()) continue;
            if (esCampoIgnorado(llave, campo.getTipo())) continue;

            if (esCuantificable(campo.getTipo()) && LLAVE_PATTERN.matcher(llave.trim()).matches()) {
                llaves.add(llave.trim());
            }
        }
        for (String demogKey : List.of("pais", "genero", "sede")) {
            if (!llaves.contains(demogKey)) {
                llaves.add(demogKey);
            }
        }
        return llaves;
    }

    public Set<String> extraerCheckboxKeys(List<FormularioCampoEntity> campos) {
        if (campos == null || campos.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> set = new HashSet<>();
        for (FormularioCampoEntity campo : campos) {
            if (campo.getTipo() == null) continue;
            String llave = campo.getLlave();
            if (llave == null || llave.isBlank()) continue;
            if (campo.getTipo() == TipoCampoEnum.CHECKBOX || campo.getTipo() == TipoCampoEnum.GRID_CHECKBOX) {
                if (LLAVE_PATTERN.matcher(llave.trim()).matches()) {
                    set.add(llave.trim());
                }
            }
        }
        return set;
    }

    public PrecalculoAnaliticaDTO ensamblarPrecalculo(List<Object[]> rows, Set<String> checkboxKeys) {
        if (rows == null || rows.isEmpty()) {
            return new PrecalculoAnaliticaDTO(Collections.emptyMap(), Collections.emptyMap());
        }

        Map<String, Map<String, Long>> acumuladosPorLlave = new HashMap<>();
        Map<String, Long> encuestadosPorLlave = new HashMap<>();

        for (Object[] row : rows) {
            if (row == null || row.length < 3) continue;
            String llave = row[0] != null ? row[0].toString() : null;
            String valor = row[1] != null ? row[1].toString() : null;
            long count = toLong(row[2]);

            if (llave == null || valor == null || valor.trim().isBlank()) {
                continue;
            }

            String raw = valor.trim();
            if (checkboxKeys != null && checkboxKeys.contains(llave)) {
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

    public boolean necesitaFallbackDemografia(Map<String, List<DataPointDTO>> cachedDataPoints) {
        if (cachedDataPoints == null) return true;
        List<DemografiaItemDTO> pais = toDemografia(cachedDataPoints.get("pais"));
        List<DemografiaItemDTO> genero = toDemografia(cachedDataPoints.get("genero"));
        List<DemografiaItemDTO> sede = toDemografia(cachedDataPoints.get("sede"));
        return pais.isEmpty() || genero.isEmpty() || sede.isEmpty();
    }

    public DashboardDemografia ensamblarDemografia(
            Map<String, List<DataPointDTO>> cachedDataPoints,
            List<Object[]> fallbackRows) {
        List<DemografiaItemDTO> pais = toDemografia(cachedDataPoints != null ? cachedDataPoints.get("pais") : null);
        List<DemografiaItemDTO> genero = toDemografia(cachedDataPoints != null ? cachedDataPoints.get("genero") : null);
        List<DemografiaItemDTO> sede = toDemografia(cachedDataPoints != null ? cachedDataPoints.get("sede") : null);

        if ((pais.isEmpty() || genero.isEmpty() || sede.isEmpty()) && fallbackRows != null) {
            List<DemografiaItemDTO> qPais = new ArrayList<>();
            List<DemografiaItemDTO> qGenero = new ArrayList<>();
            List<DemografiaItemDTO> qSede = new ArrayList<>();

            for (Object[] row : fallbackRows) {
                String cat = row[0] != null ? row[0].toString() : "";
                String label = row[1] != null ? formatLabel(row[1].toString()) : "Sin especificar";
                long val = toLong(row[2]);
                switch (cat) {
                    case "pais" -> qPais.add(new DemografiaItemDTO(label, val));
                    case "genero" -> qGenero.add(new DemografiaItemDTO(label, val));
                    case "sede" -> qSede.add(new DemografiaItemDTO(label, val));
                }
            }
            if (pais.isEmpty()) pais = qPais;
            if (genero.isEmpty()) genero = qGenero;
            if (sede.isEmpty()) sede = qSede;
        }

        return new DashboardDemografia(pais, genero, sede);
    }

    public List<CampoAnaliticaDTO> ensamblarCamposDinamicos(
            List<FormularioCampoEntity> campos,
            Map<String, List<DataPointDTO>> cachedDataPoints) {
        if (campos == null || cachedDataPoints == null) {
            return Collections.emptyList();
        }
        List<CampoAnaliticaDTO> resultado = new ArrayList<>();
        for (FormularioCampoEntity campo : campos) {
            String llave = campo.getLlave();
            List<DataPointDTO> dataPoints = cachedDataPoints.get(llave);
            if (dataPoints == null || dataPoints.isEmpty())
                continue;

            List<DemografiaItemDTO> opciones = toDemografia(dataPoints);
            long total = opciones.stream().mapToLong(DemografiaItemDTO::value).sum();
            resultado.add(new CampoAnaliticaDTO(llave, campo.getEtiqueta(),
                    campo.getTipo() != null ? campo.getTipo().name() : "TEXT", total, opciones));
        }
        return resultado;
    }

    public List<GraficoDinamicoDTO> ensamblarGraficosDinamicos(
            List<FormularioCampoEntity> campos,
            Map<String, List<DataPointDTO>> cachedDataPoints,
            Map<String, Long> totalParticipantesPorLlave) {
        if (campos == null || cachedDataPoints == null) {
            return Collections.emptyList();
        }
        List<GraficoDinamicoDTO> graficos = new ArrayList<>();
        for (FormularioCampoEntity campo : campos) {
            String llave = campo.getLlave();
            if (llave == null || llave.isBlank()) continue;
            TipoCampoEnum tipo = campo.getTipo();
            if (tipo == null || tipo == TipoCampoEnum.DOCUMENTO) continue;

            List<DataPointDTO> dataPoints = cachedDataPoints.get(llave);
            if (dataPoints == null || dataPoints.isEmpty()) continue;

            long totalRespuestas;
            if (campo.getTipo() == TipoCampoEnum.CHECKBOX || campo.getTipo() == TipoCampoEnum.GRID_CHECKBOX) {
                Long precalculado = totalParticipantesPorLlave != null ? totalParticipantesPorLlave.get(llave) : null;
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

    public List<HotelOcupacionDTO> ensamblarHoteles(List<Object[]> rows) {
        if (rows == null || rows.isEmpty()) return Collections.emptyList();
        List<HotelOcupacionDTO> hoteles = new ArrayList<>();
        for (Object[] row : rows) {
            String id = row.length > 0 && row[0] != null ? row[0].toString() : "";
            String nombre = row.length > 1 && row[1] != null ? row[1].toString() : "Hotel";
            int habs = row.length > 2 ? toInt(row[2]) : 0;
            int cap = row.length > 3 ? toInt(row[3]) : 0;
            int ocup = row.length > 4 ? toInt(row[4]) : 0;
            double pct = cap > 0 ? Math.round(((double) ocup / cap) * 1000.0) / 10.0 : 0.0;
            hoteles.add(new HotelOcupacionDTO(id, nombre, habs, cap, ocup, pct));
        }
        return hoteles;
    }

    public List<GrupoBalanceDTO> ensamblarGrupos(List<Object[]> rows) {
        if (rows == null || rows.isEmpty()) return Collections.emptyList();
        List<GrupoBalanceDTO> grupos = new ArrayList<>();
        for (Object[] row : rows) {
            String id = row.length > 0 && row[0] != null ? row[0].toString() : "";
            String nombre = row.length > 1 && row[1] != null ? row[1].toString() : "Grupo";
            String gen = row.length > 2 && row[2] != null ? row[2].toString() : "MIXTO";
            int miembros = row.length > 3 ? toInt(row[3]) : 0;
            int cap = row.length > 4 ? toInt(row[4]) : 0;
            int minE = row.length > 5 ? toInt(row[5]) : 0;
            int maxE = row.length > 6 ? toInt(row[6]) : 0;
            grupos.add(new GrupoBalanceDTO(id, nombre, gen, miembros, cap, minE, maxE));
        }
        return grupos;
    }

    public List<MetodoPagoDTO> ensamblarPagos(List<Object[]> rows) {
        if (rows == null || rows.isEmpty()) return Collections.emptyList();
        List<MetodoPagoDTO> metodosPago = new ArrayList<>();
        for (Object[] row : rows) {
            String moneda = row.length > 0 && row[0] != null ? row[0].toString() : "PEN";
            long cant = row.length > 1 ? toLong(row[1]) : 0L;
            BigDecimal total = row.length > 2 ? toBigDecimal(row[2]) : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            metodosPago.add(new MetodoPagoDTO(moneda, cant, total));
        }
        return metodosPago;
    }

    public List<DemografiaItemDTO> ensamblarTransportes(List<Object[]> rows) {
        if (rows == null || rows.isEmpty()) return Collections.emptyList();
        List<DemografiaItemDTO> transportes = new ArrayList<>();
        for (Object[] row : rows) {
            String tipo = row.length > 0 && row[0] != null ? row[0].toString() : "SIN_REGISTRAR";
            long total = row.length > 1 ? toLong(row[1]) : 0L;
            transportes.add(new DemografiaItemDTO(tipo, total));
        }
        return transportes;
    }

    public List<DemografiaItemDTO> toDemografia(List<DataPointDTO> dataPoints) {
        if (dataPoints == null || dataPoints.isEmpty())
            return Collections.emptyList();
        List<DemografiaItemDTO> list = new ArrayList<>();
        for (DataPointDTO dp : dataPoints) {
            list.add(new DemografiaItemDTO(dp.name(), dp.value()));
        }
        return list;
    }

    public String formatLabel(String raw) {
        if (raw == null)
            return "Sin especificar";
        String trimmed = raw.trim();
        if (trimmed.equalsIgnoreCase("true") || trimmed.equalsIgnoreCase("si") || trimmed.equalsIgnoreCase("sí"))
            return "Sí";
        if (trimmed.equalsIgnoreCase("false") || trimmed.equalsIgnoreCase("no"))
            return "No";
        return trimmed;
    }

    public boolean esCampoIgnorado(String llave, TipoCampoEnum tipo) {
        if (tipo == TipoCampoEnum.TEXT || tipo == TipoCampoEnum.PARAGRAPH || tipo == TipoCampoEnum.EMAIL ||
                tipo == TipoCampoEnum.TEL || tipo == TipoCampoEnum.FILE || tipo == TipoCampoEnum.DATE ||
                tipo == TipoCampoEnum.TIME || tipo == TipoCampoEnum.DATETIME || tipo == TipoCampoEnum.DATE_RANGE) {
            return true;
        }
        String l = llave.toLowerCase().trim();
        return l.equals("nombres") || l.equals("apellidos") || l.equals("email") || l.equals("telefono")
                || l.equals("codigoviaje");
    }

    public boolean esCuantificable(TipoCampoEnum tipo) {
        return tipo == TipoCampoEnum.SELECT ||
                tipo == TipoCampoEnum.RADIO ||
                tipo == TipoCampoEnum.CHECKBOX ||
                tipo == TipoCampoEnum.SCALE ||
                tipo == TipoCampoEnum.GRID_RADIO ||
                tipo == TipoCampoEnum.GRID_CHECKBOX ||
                tipo == TipoCampoEnum.NUMBER;
    }

    private void putIfPositive(Map<String, Long> map, String key, long val) {
        if (val > 0) {
            map.put(key, val);
        }
    }

    public int toInt(Object value) {
        if (value == null) return 0;
        if (value instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(value.toString().trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public long toLong(Object value) {
        if (value == null) return 0L;
        if (value instanceof Number n) return n.longValue();
        try {
            return Long.parseLong(value.toString().trim());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    public BigDecimal toBigDecimal(Object value) {
        if (value == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (value instanceof BigDecimal bd) {
            return bd.setScale(2, RoundingMode.HALF_UP);
        }
        if (value instanceof Number n) {
            try {
                return new BigDecimal(n.toString()).setScale(2, RoundingMode.HALF_UP);
            } catch (NumberFormatException e) {
                return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            }
        }
        try {
            return new BigDecimal(value.toString().trim()).setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
    }

    public double toDouble(Object value) {
        if (value == null) return 0.0;
        if (value instanceof Number n) return n.doubleValue();
        try {
            return Double.parseDouble(value.toString().trim());
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }
}
