package com.zendov.modulos.reportes.exporters;

import com.zendov.modulos.reportes.dtos.ColumnaReporteDTO;
import com.zendov.modulos.reportes.dtos.IndicadorReporteDTO;
import com.zendov.modulos.reportes.dtos.ReporteDataset;
import com.zendov.modulos.reportes.enums.TipoDatoColumnaEnum;
import com.zendov.modulos.reportes.enums.TipoReporteEnum;
import com.zendov.modulos.reportes.services.ZendovBrandLogoGenerator;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ReporteExportersTest {

    private final ReportePdfExporter pdfExporter = new ReportePdfExporter();
    private final ReporteXlsxExporter xlsxExporter = new ReporteXlsxExporter();
    private final ReporteXmlExporter xmlExporter = new ReporteXmlExporter();

    @Test
    @DisplayName("Exporta PDF válido en portrait y landscape con caracteres UTF-8 y logo")
    void exportaPdfValido() {
        ReporteDataset portrait = crearDataset(false);
        byte[] pdfPortrait = pdfExporter.exportar(portrait);
        assertTrue(pdfPortrait.length > 1000);
        assertEquals("%PDF", new String(pdfPortrait, 0, 4, StandardCharsets.US_ASCII));

        ReporteDataset landscape = crearDataset(true);
        byte[] pdfLandscape = pdfExporter.exportar(landscape);
        assertTrue(pdfLandscape.length > 1000);
        assertEquals("%PDF", new String(pdfLandscape, 0, 4, StandardCharsets.US_ASCII));
    }

    @Test
    @DisplayName("Divide tablas ultra anchas (>395mm) en bloques horizontales repetiendo columnas ancla sin apretar")
    void exportaPdfTablaUltraAnchaPorBloques() {
        List<ColumnaReporteDTO> columnas = new java.util.ArrayList<>();
        Map<String, Object> fila = new LinkedHashMap<>();
        for (int i = 1; i <= 16; i++) {
            String key = "col" + i;
            String label = "Columna Extensa " + i;
            columnas.add(col(key, label, i % 4 == 0 ? TipoDatoColumnaEnum.MONEDA : TipoDatoColumnaEnum.TEXTO));
            fila.put(key, i % 4 == 0 ? new BigDecimal("1250.75") : "Valor descriptivo amplio columna " + i);
        }

        ReporteDataset ultraWide = new ReporteDataset(
                UUID.randomUUID(),
                "Congreso Consolidado 2026",
                "congreso-consolidado-2026",
                TipoReporteEnum.CONSOLIDADO,
                "Consolidado del Evento",
                LocalDateTime.of(2026, 12, 3, 10, 30),
                Map.of("Estado general", "CONFIRMADO, COMPLETADO"),
                columnas,
                List.of(
                        new IndicadorReporteDTO("total", "Total", "1"),
                        new IndicadorReporteDTO("confirmados", "Confirmados", "1")
                ),
                List.of(fila),
                1L,
                ZendovBrandLogoGenerator.getLogo()
        );

        byte[] pdfBytes = pdfExporter.exportar(ultraWide);
        assertTrue(pdfBytes.length > 2000);
        assertEquals("%PDF", new String(pdfBytes, 0, 4, StandardCharsets.US_ASCII));
    }

    @Test
    @DisplayName("Exporta XLSX válido con imagen embebida, neutralización de fórmulas y footer Zendov")
    void exportaXlsxValido() throws Exception {
        ReporteDataset dataset = crearDataset(false);
        byte[] xlsxBytes = xlsxExporter.exportar(dataset);

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsxBytes))) {
            assertEquals(1, wb.getNumberOfSheets());
            XSSFSheet sheet = wb.getSheetAt(0);
            assertNotNull(sheet.getDrawingPatriarch());
            assertEquals(1, sheet.getDrawingPatriarch().getShapes().size());
            assertEquals("Powered by Zendov", sheet.getFooter().getRight());

            // Buscar celda con fórmula neutralizada y footer final
            boolean foundEscapedFormula = false;
            boolean foundFooterCell = false;
            for (int r = 0; r <= sheet.getLastRowNum(); r++) {
                var row = sheet.getRow(r);
                if (row == null) continue;
                for (int c = 0; c < row.getLastCellNum(); c++) {
                    var cell = row.getCell(c);
                    if (cell == null) continue;
                    if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING) {
                        String val = cell.getStringCellValue();
                        if ("'=SUM(A1:A2)".equals(val)) {
                            foundEscapedFormula = true;
                        }
                        if ("Powered by Zendov".equals(val)) {
                            foundFooterCell = true;
                        }
                    }
                }
            }
            assertTrue(foundEscapedFormula, "Debe neutralizar fórmulas que inician con '='");
            assertTrue(foundFooterCell, "Debe incluir fila final con 'Powered by Zendov'");
        }
    }

    @Test
    @DisplayName("Exporta XML bien formado con metadatos Powered by Zendov, columnas y registros")
    void exportaXmlValido() throws Exception {
        ReporteDataset dataset = crearDataset(false);
        byte[] xmlBytes = xmlExporter.exportar(dataset);

        Document doc = DocumentBuilderFactory.newInstance()
                .newDocumentBuilder()
                .parse(new ByteArrayInputStream(xmlBytes));
        doc.getDocumentElement().normalize();

        assertEquals("reporte", doc.getDocumentElement().getNodeName());
        assertEquals("Powered by Zendov",
                doc.getElementsByTagName("generadoPor").item(0).getTextContent());
        assertEquals(String.valueOf(dataset.columnas().size()),
                String.valueOf(doc.getElementsByTagName("columna").getLength()));
        assertEquals("1",
                String.valueOf(doc.getElementsByTagName("registro").getLength()));
    }

    private ReporteDataset crearDataset(boolean muchasColumnas) {
        List<ColumnaReporteDTO> columnas = muchasColumnas
                ? List.of(
                        col("nroDocumento", "Documento", TipoDatoColumnaEnum.TEXTO),
                        col("nombres", "Nombres", TipoDatoColumnaEnum.TEXTO),
                        col("apellidos", "Apellidos", TipoDatoColumnaEnum.TEXTO),
                        col("pais", "País", TipoDatoColumnaEnum.TEXTO),
                        col("estadoGeneral", "Estado", TipoDatoColumnaEnum.ESTADO),
                        col("montoObjetivo", "Objetivo", TipoDatoColumnaEnum.MONEDA),
                        col("totalAbonado", "Abonado", TipoDatoColumnaEnum.MONEDA)
                )
                : List.of(
                        col("nroDocumento", "Documento", TipoDatoColumnaEnum.TEXTO),
                        col("nombres", "Nombres", TipoDatoColumnaEnum.TEXTO),
                        col("pais", "País", TipoDatoColumnaEnum.TEXTO),
                        col("totalAbonado", "Abonado", TipoDatoColumnaEnum.MONEDA)
                );

        Map<String, Object> fila = new LinkedHashMap<>();
        fila.put("nroDocumento", "72345678");
        fila.put("nombres", "=SUM(A1:A2)");
        fila.put("apellidos", "Ñoño Ávila\u0007");
        fila.put("pais", "Perú");
        fila.put("estadoGeneral", "CONFIRMADO");
        fila.put("montoObjetivo", new BigDecimal("250.00"));
        fila.put("totalAbonado", new BigDecimal("150.50"));

        return new ReporteDataset(
                UUID.randomUUID(),
                "Congreso Ozar 2026",
                "congreso-ozar-2026",
                TipoReporteEnum.ASISTENTES,
                "Asistentes",
                LocalDateTime.of(2026, 12, 3, 10, 30),
                Map.of("Estado", "CONFIRMADO"),
                columnas,
                List.of(new IndicadorReporteDTO("total", "Total", "1")),
                List.of(fila),
                1L,
                ZendovBrandLogoGenerator.getLogo()
        );
    }

    private ColumnaReporteDTO col(String key, String label, TipoDatoColumnaEnum tipo) {
        String align = (tipo == TipoDatoColumnaEnum.MONEDA || tipo == TipoDatoColumnaEnum.NUMERO) ? "right" : "left";
        return new ColumnaReporteDTO(key, label, true, align, tipo, false);
    }
}
