package com.zendov.modulos.reportes.exporters;

import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import com.zendov.modulos.reportes.dtos.ColumnaReporteDTO;
import com.zendov.modulos.reportes.dtos.ReporteDataset;
import com.zendov.modulos.reportes.enums.TipoDatoColumnaEnum;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
public class ReportePdfExporter {

    private static final DateTimeFormatter FECHA_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final SpringTemplateEngine TEMPLATE_ENGINE = crearTemplateEngine();

    private final Semaphore pdfSemaphore = new Semaphore(2);

    private static SpringTemplateEngine crearTemplateEngine() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.XML);
        resolver.setCharacterEncoding("UTF-8");
        resolver.setCacheable(true);
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        return engine;
    }

    public byte[] exportar(ReporteDataset dataset) {
        String html = renderizarHtml(dataset);
        return renderizarPdf(html);
    }

    private static final int USABLE_A4_PORTRAIT_MM = 194;
    private static final int USABLE_A4_LANDSCAPE_MM = 281;
    private static final int USABLE_A3_LANDSCAPE_MM = 395;

    private String renderizarHtml(ReporteDataset dataset) {
        Context ctx = new Context();
        String fecha = dataset.generadoEn().format(FECHA_FMT);

        String logoBase64 = dataset.logo() != null && dataset.logo().pngBytes() != null
                ? Base64.getEncoder().encodeToString(dataset.logo().pngBytes())
                : null;

        List<Map<String, String>> filasFormateadas = new ArrayList<>(dataset.filas().size());
        for (Map<String, Object> fila : dataset.filas()) {
            Map<String, String> rowOut = new LinkedHashMap<>(dataset.columnas().size());
            for (ColumnaReporteDTO col : dataset.columnas()) {
                rowOut.put(col.key(), formatearCelda(fila.get(col.key()), col.tipoDato()));
            }
            filasFormateadas.add(rowOut);
        }

        List<ColumnaReporteDTO> columnas = dataset.columnas();
        int[] anchosMm = estimarAnchosMm(columnas, filasFormateadas);
        int totalMm = 0;
        for (int w : anchosMm) {
            totalMm += w;
        }

        String pageSize;
        int usableMm;
        if (totalMm <= USABLE_A4_PORTRAIT_MM && columnas.size() <= 6) {
            pageSize = "A4 portrait";
            usableMm = USABLE_A4_PORTRAIT_MM;
        } else if (totalMm <= USABLE_A4_LANDSCAPE_MM) {
            pageSize = "A4 landscape";
            usableMm = USABLE_A4_LANDSCAPE_MM;
        } else {
            pageSize = "A3 landscape";
            usableMm = USABLE_A3_LANDSCAPE_MM;
        }

        List<PdfTablaBloque> bloques = construirBloques(columnas, anchosMm, usableMm);

        String pageCss = String.format(
                """
                        @page {
                            size: %s;
                            margin: 8mm 8mm 11mm 8mm;
                            @bottom-left {
                                content: "%s  ·  Página " counter(page) " de " counter(pages);
                                font-family: 'Liberation Sans', sans-serif;
                                font-size: 7pt;
                                color: #5C564E;
                            }
                            @bottom-right {
                                content: "Powered by Zendov";
                                font-family: 'Liberation Sans', sans-serif;
                                font-size: 7.5pt;
                                font-weight: bold;
                                color: #5C564E;
                            }
                        }
                        """,
                pageSize,
                fecha
        );

        String filtrosTexto = formatearFiltros(dataset.filtrosAplicados());

        ctx.setVariable("pageCss", pageCss);
        ctx.setVariable("titulo", dataset.titulo());
        ctx.setVariable("nombreEvento", dataset.nombreEvento());
        ctx.setVariable("fechaGeneracion", fecha);
        ctx.setVariable("totalRegistros", dataset.totalRegistros());
        ctx.setVariable("logoBase64", logoBase64);
        ctx.setVariable("filtrosTexto", filtrosTexto);
        ctx.setVariable("indicadores", dataset.indicadores());
        ctx.setVariable("bloques", bloques);
        ctx.setVariable("filas", filasFormateadas);

        return TEMPLATE_ENGINE.process("reportes/reporte", ctx);
    }

    private int[] estimarAnchosMm(List<ColumnaReporteDTO> columnas, List<Map<String, String>> filasFormateadas) {
        int count = columnas.size();
        int[] widths = new int[count];
        int sampleLimit = Math.min(filasFormateadas.size(), 60);

        for (int i = 0; i < count; i++) {
            ColumnaReporteDTO col = columnas.get(i);
            int maxLen = col.label() != null ? col.label().length() : 6;
            for (int r = 0; r < sampleLimit; r++) {
                String val = filasFormateadas.get(r).get(col.key());
                if (val != null) {
                    maxLen = Math.max(maxLen, Math.min(42, val.length()));
                }
            }
            TipoDatoColumnaEnum tipo = col.tipoDato() != null ? col.tipoDato() : TipoDatoColumnaEnum.TEXTO;
            int minBase = switch (tipo) {
                case NUMERO, BOOLEANO -> 16;
                case MONEDA -> 22;
                case FECHA -> 26;
                case ESTADO -> 23;
                case TEXTO -> 22;
            };
            int estimated = (int) Math.round(maxLen * 1.85 + 6);
            widths[i] = Math.max(minBase, Math.min(54, estimated));
        }
        return widths;
    }

    private List<PdfTablaBloque> construirBloques(
            List<ColumnaReporteDTO> columnas,
            int[] anchosMm,
            int usableMm
    ) {
        if (columnas.isEmpty()) {
            return List.of();
        }

        int totalMm = 0;
        for (int w : anchosMm) {
            totalMm += w;
        }
        if (totalMm <= usableMm || columnas.size() <= 3) {
            return List.of(new PdfTablaBloque(null, columnas, calcularPorcentajes(anchosMm), false));
        }

        int anchorCount = Math.min(2, Math.max(1, columnas.size() - 2));
        if (anchorCount == 2 && (anchosMm[0] + anchosMm[1]) > usableMm * 0.45) {
            anchorCount = 1;
        }

        int anchorSum = 0;
        for (int a = 0; a < anchorCount; a++) {
            anchorSum += anchosMm[a];
        }

        List<List<Integer>> gruposIndices = new ArrayList<>();
        int cursor = anchorCount;
        while (cursor < columnas.size()) {
            List<Integer> grupo = new ArrayList<>();
            for (int a = 0; a < anchorCount; a++) {
                grupo.add(a);
            }
            int used = anchorSum;
            boolean addedExtra = false;
            while (cursor < columnas.size()) {
                int w = anchosMm[cursor];
                if (addedExtra && used + w > usableMm) {
                    break;
                }
                grupo.add(cursor);
                used += w;
                cursor++;
                addedExtra = true;
            }
            gruposIndices.add(grupo);
        }

        List<PdfTablaBloque> bloques = new ArrayList<>(gruposIndices.size());
        int totalBloques = gruposIndices.size();
        for (int b = 0; b < totalBloques; b++) {
            List<Integer> idxs = gruposIndices.get(b);
            List<ColumnaReporteDTO> colsBloque = new ArrayList<>(idxs.size());
            int[] mmBloque = new int[idxs.size()];
            for (int k = 0; k < idxs.size(); k++) {
                int idx = idxs.get(k);
                colsBloque.add(columnas.get(idx));
                mmBloque[k] = anchosMm[idx];
            }
            String subtitulo = totalBloques > 1
                    ? String.format("Sección %d de %d (%d columnas)", b + 1, totalBloques, colsBloque.size())
                    : null;
            bloques.add(new PdfTablaBloque(subtitulo, colsBloque, calcularPorcentajes(mmBloque), b > 0));
        }
        return bloques;
    }

    private List<Integer> calcularPorcentajes(int[] mmWidths) {
        int sum = 0;
        for (int w : mmWidths) {
            sum += w;
        }
        List<Integer> pcts = new ArrayList<>(mmWidths.length);
        if (sum <= 0) {
            int base = 100 / Math.max(1, mmWidths.length);
            int rem = 100 - (base * mmWidths.length);
            for (int i = 0; i < mmWidths.length; i++) {
                pcts.add(base + (i == mmWidths.length - 1 ? rem : 0));
            }
            return pcts;
        }

        int accumulated = 0;
        int maxIdx = 0;
        for (int i = 0; i < mmWidths.length; i++) {
            int pct = Math.max(1, (int) Math.round((mmWidths[i] * 100.0) / sum));
            pcts.add(pct);
            accumulated += pct;
            if (mmWidths[i] > mmWidths[maxIdx]) {
                maxIdx = i;
            }
        }
        int diff = 100 - accumulated;
        if (diff != 0 && !pcts.isEmpty()) {
            pcts.set(maxIdx, Math.max(1, pcts.get(maxIdx) + diff));
        }
        return pcts;
    }

    public record PdfTablaBloque(
            String subtitulo,
            List<ColumnaReporteDTO> columnas,
            List<Integer> anchosPct,
            boolean saltoPagina
    ) {
    }

    private byte[] renderizarPdf(String html) {
        boolean acquired = false;
        try {
            acquired = pdfSemaphore.tryAcquire(30, TimeUnit.SECONDS);
            if (!acquired) {
                throw new IllegalStateException("Servidor ocupado generando reportes PDF. Reintente en unos momentos.");
            }

            String cleanHtml = html.replace("\uFEFF", "").trim();
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.useFastMode();
            builder.useFont(() -> openFont("/fonts/LiberationSans-Regular.ttf"),
                    "Liberation Sans", 400, BaseRendererBuilder.FontStyle.NORMAL, true);
            builder.useFont(() -> openFont("/fonts/LiberationSans-Bold.ttf"),
                    "Liberation Sans", 700, BaseRendererBuilder.FontStyle.NORMAL, true);
            builder.useUriResolver((baseUri, uri) -> {
                if (uri != null && (uri.startsWith("data:image/png;base64,") || uri.startsWith("data:image/jpeg;base64,"))) {
                    return uri;
                }
                return null;
            });
            builder.withHtmlContent(cleanHtml, null);
            builder.toStream(baos);
            builder.run();
            return baos.toByteArray();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupción durante la generación del PDF.", e);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            log.error("[ReportePdfExporter] Error generando reporte PDF: {}", e.getMessage(), e);
            throw new IllegalStateException("No se pudo generar el reporte PDF.", e);
        } finally {
            if (acquired) {
                pdfSemaphore.release();
            }
        }
    }

    private InputStream openFont(String path) {
        InputStream is = ReportePdfExporter.class.getResourceAsStream(path);
        if (is == null) {
            throw new IllegalStateException("Fuente PDF no encontrada: " + path);
        }
        return is;
    }

    private String formatearCelda(Object val, TipoDatoColumnaEnum tipoDato) {
        if (val == null) {
            return "—";
        }
        if (tipoDato == TipoDatoColumnaEnum.MONEDA) {
            if (val instanceof BigDecimal bd) {
                return String.format(Locale.US, "%,.2f", bd);
            }
            if (val instanceof Number n) {
                return String.format(Locale.US, "%,.2f", n.doubleValue());
            }
        }
        String text = String.valueOf(val).trim();
        return text.isEmpty() ? "—" : text;
    }

    private String formatearFiltros(Map<String, String> filtros) {
        if (filtros == null || filtros.isEmpty()) {
            return "";
        }
        List<String> parts = new ArrayList<>(filtros.size());
        filtros.forEach((k, v) -> parts.add(k + ": " + v));
        return String.join("  |  ", parts);
    }
}
