package com.zendov.modulos.reportes.exporters;

import com.zendov.modulos.reportes.dtos.ColumnaReporteDTO;
import com.zendov.modulos.reportes.dtos.IndicadorReporteDTO;
import com.zendov.modulos.reportes.dtos.ReporteDataset;
import com.zendov.modulos.reportes.dtos.ResolvedLogo;
import com.zendov.modulos.reportes.enums.TipoDatoColumnaEnum;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.ClientAnchor;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFClientAnchor;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFDrawing;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFPicture;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

@Component
public class ReporteXlsxExporter {

    private static final DateTimeFormatter FECHA_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    public byte[] exportar(ReporteDataset dataset) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            XSSFSheet sheet = workbook.createSheet(sanitizarNombreHoja(dataset.titulo()));
            sheet.setDisplayGridlines(true);

            int totalCols = Math.max(1, dataset.columnas().size());

            // Estilos base
            XSSFCellStyle titleStyle = createTitleStyle(workbook);
            XSSFCellStyle eventStyle = createEventStyle(workbook);
            XSSFCellStyle metaStyle = createMetaStyle(workbook);
            XSSFCellStyle kpiLabelStyle = createKpiLabelStyle(workbook);
            XSSFCellStyle kpiValueStyle = createKpiValueStyle(workbook);
            XSSFCellStyle headerLeftStyle = createTableHeaderStyle(workbook, HorizontalAlignment.LEFT);
            XSSFCellStyle headerRightStyle = createTableHeaderStyle(workbook, HorizontalAlignment.RIGHT);
            XSSFCellStyle textCellStyle = createDataCellStyle(workbook, HorizontalAlignment.LEFT, false, null);
            XSSFCellStyle textAltStyle = createDataCellStyle(workbook, HorizontalAlignment.LEFT, true, null);
            XSSFCellStyle numberCellStyle = createDataCellStyle(workbook, HorizontalAlignment.RIGHT, false, null);
            XSSFCellStyle numberAltStyle = createDataCellStyle(workbook, HorizontalAlignment.RIGHT, true, null);
            DataFormat dataFormat = workbook.createDataFormat();
            short currencyFormat = dataFormat.getFormat("#,##0.00");
            XSSFCellStyle moneyCellStyle = createDataCellStyle(workbook, HorizontalAlignment.RIGHT, false, currencyFormat);
            XSSFCellStyle moneyAltStyle = createDataCellStyle(workbook, HorizontalAlignment.RIGHT, true, currencyFormat);
            XSSFCellStyle footerStyle = createFooterRightStyle(workbook);

            // Cabecera superior (filas 0..2)
            XSSFRow r0 = sheet.createRow(0);
            r0.setHeightInPoints(24);
            XSSFCell cTitle = r0.createCell(0);
            cTitle.setCellValue(neutralizarFormula(dataset.titulo()));
            cTitle.setCellStyle(titleStyle);

            XSSFRow r1 = sheet.createRow(1);
            r1.setHeightInPoints(18);
            XSSFCell cEvent = r1.createCell(0);
            cEvent.setCellValue(neutralizarFormula(dataset.nombreEvento()));
            cEvent.setCellStyle(eventStyle);

            XSSFRow r2 = sheet.createRow(2);
            r2.setHeightInPoints(16);
            XSSFCell cMeta = r2.createCell(0);
            cMeta.setCellValue("Generado: " + dataset.generadoEn().format(FECHA_FMT)
                    + " · Registros: " + dataset.totalRegistros());
            cMeta.setCellStyle(metaStyle);

            if (totalCols > 2) {
                int mergeEnd = Math.max(0, totalCols - 2);
                if (mergeEnd > 0) {
                    sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, mergeEnd));
                    sheet.addMergedRegion(new CellRangeAddress(1, 1, 0, mergeEnd));
                    sheet.addMergedRegion(new CellRangeAddress(2, 2, 0, mergeEnd));
                }
            }

            // Fila de KPIs (fila 4)
            int currentRow = 4;
            List<IndicadorReporteDTO> kpis = dataset.indicadores();
            if (kpis != null && !kpis.isEmpty()) {
                XSSFRow kpiRow = sheet.createRow(currentRow++);
                kpiRow.setHeightInPoints(20);
                int colIdx = 0;
                for (IndicadorReporteDTO kpi : kpis) {
                    if (colIdx >= totalCols) {
                        break;
                    }
                    XSSFCell cell = kpiRow.createCell(colIdx);
                    cell.setCellValue(neutralizarFormula(kpi.label() + ": " + kpi.valor()));
                    cell.setCellStyle(colIdx == 0 ? kpiValueStyle : kpiLabelStyle);
                    colIdx++;
                }
                currentRow++;
            }

            // Encabezado de tabla
            int headerRowIdx = currentRow++;
            XSSFRow headerRow = sheet.createRow(headerRowIdx);
            headerRow.setHeightInPoints(24);
            List<ColumnaReporteDTO> cols = dataset.columnas();
            int[] maxLengths = new int[cols.size()];
            for (int i = 0; i < cols.size(); i++) {
                ColumnaReporteDTO col = cols.get(i);
                XSSFCell cell = headerRow.createCell(i);
                cell.setCellValue(neutralizarFormula(col.label()));
                cell.setCellStyle("right".equals(col.align()) ? headerRightStyle : headerLeftStyle);
                maxLengths[i] = Math.max(12, col.label().length() + 4);
            }

            // Filas de datos
            List<Map<String, Object>> filas = dataset.filas();
            for (int rowIdx = 0; rowIdx < filas.size(); rowIdx++) {
                XSSFRow row = sheet.createRow(currentRow++);
                row.setHeightInPoints(19);
                boolean alt = (rowIdx % 2 == 1);
                Map<String, Object> fila = filas.get(rowIdx);

                for (int colIdx = 0; colIdx < cols.size(); colIdx++) {
                    ColumnaReporteDTO col = cols.get(colIdx);
                    XSSFCell cell = row.createCell(colIdx);
                    Object rawVal = fila.get(col.key());

                    int len = escribirCelda(
                            cell,
                            rawVal,
                            col,
                            alt ? textAltStyle : textCellStyle,
                            alt ? numberAltStyle : numberCellStyle,
                            alt ? moneyAltStyle : moneyCellStyle
                    );
                    if (len > maxLengths[colIdx]) {
                        maxLengths[colIdx] = len;
                    }
                }
            }

            // Ancho de columnas con límites seguros
            for (int i = 0; i < cols.size(); i++) {
                int widthChars = Math.min(40, Math.max(12, maxLengths[i] + 3));
                sheet.setColumnWidth(i, widthChars * 256);
            }

            // Freeze pane y autofiltro sobre la tabla
            sheet.createFreezePane(0, headerRowIdx + 1);
            if (!cols.isEmpty()) {
                int lastDataRow = Math.max(headerRowIdx, headerRowIdx + filas.size());
                sheet.setAutoFilter(new CellRangeAddress(headerRowIdx, lastDataRow, 0, cols.size() - 1));
            }

            // Insertar logo pequeño en esquina superior derecha después de fijar anchos
            insertarLogoSuperiorDerecho(workbook, sheet, dataset.logo(), totalCols);

            // Footer derecho en hoja y al pie de impresión
            currentRow++;
            XSSFRow footerRow = sheet.createRow(currentRow);
            footerRow.setHeightInPoints(18);
            XSSFCell footerCell = footerRow.createCell(totalCols - 1);
            footerCell.setCellValue("Powered by Zendov");
            footerCell.setCellStyle(footerStyle);
            sheet.getFooter().setRight("Powered by Zendov");

            workbook.write(baos);
            return baos.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo generar el archivo Excel (.xlsx).", e);
        }
    }

    private void insertarLogoSuperiorDerecho(
            XSSFWorkbook workbook,
            XSSFSheet sheet,
            ResolvedLogo logo,
            int totalCols
    ) {
        if (logo == null || logo.pngBytes() == null || logo.pngBytes().length == 0) {
            return;
        }
        int pictureIdx = workbook.addPicture(logo.pngBytes(), Workbook.PICTURE_TYPE_PNG);
        XSSFDrawing drawing = sheet.createDrawingPatriarch();

        int anchorCol = Math.max(0, totalCols - 1);
        XSSFClientAnchor anchor = new XSSFClientAnchor(0, 0, 0, 0, anchorCol, 0, anchorCol, 0);
        anchor.setAnchorType(ClientAnchor.AnchorType.MOVE_DONT_RESIZE);

        XSSFPicture picture = drawing.createPicture(anchor, pictureIdx);
        double targetMaxHeightPx = 42.0;
        double targetMaxWidthPx = 140.0;
        double imgW = Math.max(1.0, logo.width());
        double imgH = Math.max(1.0, logo.height());
        double scale = Math.min(targetMaxHeightPx / imgH, targetMaxWidthPx / imgW);
        picture.resize(scale);
    }

    private int escribirCelda(
            XSSFCell cell,
            Object rawVal,
            ColumnaReporteDTO col,
            XSSFCellStyle textStyle,
            XSSFCellStyle numberStyle,
            XSSFCellStyle moneyStyle
    ) {
        if (rawVal == null) {
            cell.setCellValue("—");
            cell.setCellStyle(textStyle);
            return 1;
        }

        if (col.tipoDato() == TipoDatoColumnaEnum.MONEDA && rawVal instanceof Number num) {
            double d = rawVal instanceof BigDecimal bd ? bd.doubleValue() : num.doubleValue();
            cell.setCellValue(d);
            cell.setCellStyle(moneyStyle);
            return 12;
        }

        if (col.tipoDato() == TipoDatoColumnaEnum.NUMERO && rawVal instanceof Number num) {
            cell.setCellValue(num.doubleValue());
            cell.setCellStyle(numberStyle);
            return String.valueOf(num).length();
        }

        String text = String.valueOf(rawVal).trim();
        if (text.isEmpty()) {
            cell.setCellValue("—");
            cell.setCellStyle(textStyle);
            return 1;
        }
        cell.setCellValue(neutralizarFormula(text));
        cell.setCellStyle(textStyle);
        return text.length();
    }

    static String neutralizarFormula(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        char first = value.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            return "'" + value;
        }
        return value;
    }

    private String sanitizarNombreHoja(String title) {
        if (title == null || title.isBlank()) {
            return "Reporte";
        }
        String clean = title.replaceAll("[\\\\/?*\\[\\]:]", " ").trim();
        if (clean.length() > 31) {
            clean = clean.substring(0, 31).trim();
        }
        return clean.isEmpty() ? "Reporte" : clean;
    }

    private XSSFCellStyle createTitleStyle(XSSFWorkbook wb) {
        XSSFCellStyle style = wb.createCellStyle();
        XSSFFont font = wb.createFont();
        font.setFontName("Calibri");
        font.setFontHeightInPoints((short) 14);
        font.setBold(true);
        font.setColor(rgb(0x17, 0x16, 0x15));
        style.setFont(font);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        return style;
    }

    private XSSFCellStyle createEventStyle(XSSFWorkbook wb) {
        XSSFCellStyle style = wb.createCellStyle();
        XSSFFont font = wb.createFont();
        font.setFontName("Calibri");
        font.setFontHeightInPoints((short) 11);
        font.setBold(true);
        font.setColor(rgb(0x00, 0xA3, 0x5C));
        style.setFont(font);
        return style;
    }

    private XSSFCellStyle createMetaStyle(XSSFWorkbook wb) {
        XSSFCellStyle style = wb.createCellStyle();
        XSSFFont font = wb.createFont();
        font.setFontName("Calibri");
        font.setFontHeightInPoints((short) 10);
        font.setColor(rgb(0x5C, 0x56, 0x4E));
        style.setFont(font);
        return style;
    }

    private XSSFCellStyle createKpiValueStyle(XSSFWorkbook wb) {
        XSSFCellStyle style = wb.createCellStyle();
        XSSFFont font = wb.createFont();
        font.setFontName("Calibri");
        font.setFontHeightInPoints((short) 10);
        font.setBold(true);
        font.setColor(rgb(0x17, 0x16, 0x15));
        style.setFont(font);
        style.setFillForegroundColor(rgb(0xF7, 0xF6, 0xF3));
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        setThinBorders(style, rgb(0xE5, 0xE7, 0xEB));
        return style;
    }

    private XSSFCellStyle createKpiLabelStyle(XSSFWorkbook wb) {
        XSSFCellStyle style = wb.createCellStyle();
        XSSFFont font = wb.createFont();
        font.setFontName("Calibri");
        font.setFontHeightInPoints((short) 10);
        font.setBold(true);
        font.setColor(rgb(0x5C, 0x56, 0x4E));
        style.setFont(font);
        style.setFillForegroundColor(rgb(0xF7, 0xF6, 0xF3));
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        setThinBorders(style, rgb(0xE5, 0xE7, 0xEB));
        return style;
    }

    private XSSFCellStyle createTableHeaderStyle(XSSFWorkbook wb, HorizontalAlignment align) {
        XSSFCellStyle style = wb.createCellStyle();
        XSSFFont font = wb.createFont();
        font.setFontName("Calibri");
        font.setFontHeightInPoints((short) 10);
        font.setBold(true);
        font.setColor(rgb(0xFF, 0xFF, 0xFF));
        style.setFont(font);
        style.setFillForegroundColor(rgb(0x17, 0x16, 0x15));
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setAlignment(align);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        setThinBorders(style, rgb(0x17, 0x16, 0x15));
        return style;
    }

    private XSSFCellStyle createDataCellStyle(
            XSSFWorkbook wb,
            HorizontalAlignment align,
            boolean alt,
            Short dataFormat
    ) {
        XSSFCellStyle style = wb.createCellStyle();
        XSSFFont font = wb.createFont();
        font.setFontName("Calibri");
        font.setFontHeightInPoints((short) 10);
        font.setColor(rgb(0x17, 0x16, 0x15));
        style.setFont(font);
        style.setAlignment(align);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        if (alt) {
            style.setFillForegroundColor(rgb(0xF9, 0xFA, 0xFB));
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        }
        if (dataFormat != null) {
            style.setDataFormat(dataFormat);
        }
        setThinBorders(style, rgb(0xE5, 0xE7, 0xEB));
        return style;
    }

    private XSSFCellStyle createFooterRightStyle(XSSFWorkbook wb) {
        XSSFCellStyle style = wb.createCellStyle();
        XSSFFont font = wb.createFont();
        font.setFontName("Calibri");
        font.setFontHeightInPoints((short) 9);
        font.setBold(true);
        font.setColor(rgb(0x5C, 0x56, 0x4E));
        style.setFont(font);
        style.setAlignment(HorizontalAlignment.RIGHT);
        return style;
    }

    private void setThinBorders(XSSFCellStyle style, XSSFColor color) {
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        style.setTopBorderColor(color);
        style.setBottomBorderColor(color);
        style.setLeftBorderColor(color);
        style.setRightBorderColor(color);
    }

    private XSSFColor rgb(int r, int g, int b) {
        return new XSSFColor(new byte[]{(byte) r, (byte) g, (byte) b}, null);
    }
}
