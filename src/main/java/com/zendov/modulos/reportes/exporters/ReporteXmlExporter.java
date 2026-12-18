package com.zendov.modulos.reportes.exporters;

import com.zendov.modulos.reportes.dtos.ColumnaReporteDTO;
import com.zendov.modulos.reportes.dtos.IndicadorReporteDTO;
import com.zendov.modulos.reportes.dtos.ReporteDataset;
import org.springframework.stereotype.Component;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.Map;

@Component
public class ReporteXmlExporter {

    private static final DateTimeFormatter ISO_FMT = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    private static final XMLOutputFactory XML_FACTORY = XMLOutputFactory.newInstance();

    public byte[] exportar(ReporteDataset dataset) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            XMLStreamWriter writer = XML_FACTORY.createXMLStreamWriter(baos, StandardCharsets.UTF_8.name());
            writer.writeStartDocument("UTF-8", "1.0");
            writer.writeCharacters("\n");

            writer.writeStartElement("reporte");
            writer.writeAttribute("tipo", dataset.tipo().name());
            writer.writeAttribute("eventoId", dataset.eventoId().toString());
            writer.writeCharacters("\n");

            escribirMetadatos(writer, dataset);
            escribirColumnas(writer, dataset);
            escribirRegistros(writer, dataset);

            writer.writeEndElement(); // </reporte>
            writer.writeCharacters("\n");
            writer.writeEndDocument();
            writer.flush();
            writer.close();
            return baos.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo generar el archivo XML del reporte.", e);
        }
    }

    private void escribirMetadatos(XMLStreamWriter w, ReporteDataset dataset) throws XMLStreamException {
        indent(w, 1);
        w.writeStartElement("metadatos");
        w.writeCharacters("\n");

        writeElement(w, 2, "titulo", dataset.titulo());
        writeElement(w, 2, "evento", dataset.nombreEvento());
        writeElement(w, 2, "slug", dataset.slugEvento());
        writeElement(w, 2, "generadoEn", dataset.generadoEn().format(ISO_FMT));
        writeElement(w, 2, "generadoPor", "Powered by Zendov");
        writeElement(w, 2, "logoOrigen", dataset.logo() != null ? dataset.logo().origen() : "ZENDOV");
        writeElement(w, 2, "totalRegistros", String.valueOf(dataset.totalRegistros()));

        indent(w, 2);
        w.writeStartElement("filtros");
        w.writeCharacters("\n");
        if (dataset.filtrosAplicados() != null) {
            for (Map.Entry<String, String> entry : dataset.filtrosAplicados().entrySet()) {
                indent(w, 3);
                w.writeStartElement("filtro");
                w.writeAttribute("nombre", sanitizeXml(entry.getKey()));
                w.writeCharacters(sanitizeXml(entry.getValue()));
                w.writeEndElement();
                w.writeCharacters("\n");
            }
        }
        indent(w, 2);
        w.writeEndElement(); // </filtros>
        w.writeCharacters("\n");

        indent(w, 2);
        w.writeStartElement("resumen");
        w.writeCharacters("\n");
        if (dataset.indicadores() != null) {
            for (IndicadorReporteDTO kpi : dataset.indicadores()) {
                indent(w, 3);
                w.writeStartElement("indicador");
                w.writeAttribute("clave", sanitizeXml(kpi.key()));
                w.writeAttribute("etiqueta", sanitizeXml(kpi.label()));
                w.writeCharacters(sanitizeXml(kpi.valor()));
                w.writeEndElement();
                w.writeCharacters("\n");
            }
        }
        indent(w, 2);
        w.writeEndElement(); // </resumen>
        w.writeCharacters("\n");

        indent(w, 1);
        w.writeEndElement(); // </metadatos>
        w.writeCharacters("\n");
    }

    private void escribirColumnas(XMLStreamWriter w, ReporteDataset dataset) throws XMLStreamException {
        indent(w, 1);
        w.writeStartElement("columnas");
        w.writeCharacters("\n");
        for (ColumnaReporteDTO col : dataset.columnas()) {
            indent(w, 2);
            w.writeStartElement("columna");
            w.writeAttribute("clave", sanitizeXml(col.key()));
            w.writeAttribute("etiqueta", sanitizeXml(col.label()));
            w.writeAttribute("tipo", col.tipoDato().name());
            w.writeEndElement();
            w.writeCharacters("\n");
        }
        indent(w, 1);
        w.writeEndElement(); // </columnas>
        w.writeCharacters("\n");
    }

    private void escribirRegistros(XMLStreamWriter w, ReporteDataset dataset) throws XMLStreamException {
        indent(w, 1);
        w.writeStartElement("registros");
        w.writeAttribute("cantidad", String.valueOf(dataset.filas().size()));
        w.writeCharacters("\n");

        int index = 1;
        for (Map<String, Object> fila : dataset.filas()) {
            indent(w, 2);
            w.writeStartElement("registro");
            w.writeAttribute("indice", String.valueOf(index++));
            w.writeCharacters("\n");

            for (ColumnaReporteDTO col : dataset.columnas()) {
                Object val = fila.get(col.key());
                indent(w, 3);
                w.writeStartElement("campo");
                w.writeAttribute("clave", sanitizeXml(col.key()));
                if (val != null) {
                    w.writeCharacters(sanitizeXml(formatValue(val)));
                }
                w.writeEndElement();
                w.writeCharacters("\n");
            }

            indent(w, 2);
            w.writeEndElement(); // </registro>
            w.writeCharacters("\n");
        }

        indent(w, 1);
        w.writeEndElement(); // </registros>
        w.writeCharacters("\n");
    }

    private void writeElement(XMLStreamWriter w, int level, String tag, String value) throws XMLStreamException {
        indent(w, level);
        w.writeStartElement(tag);
        if (value != null) {
            w.writeCharacters(sanitizeXml(value));
        }
        w.writeEndElement();
        w.writeCharacters("\n");
    }

    private void indent(XMLStreamWriter w, int level) throws XMLStreamException {
        for (int i = 0; i < level; i++) {
            w.writeCharacters("  ");
        }
    }

    private String formatValue(Object val) {
        if (val instanceof BigDecimal bd) {
            return bd.setScale(2, RoundingMode.HALF_UP).toPlainString();
        }
        return String.valueOf(val);
    }

    static String sanitizeXml(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == 0x9 || c == 0xA || c == 0xD
                    || (c >= 0x20 && c <= 0xD7FF)
                    || (c >= 0xE000 && c <= 0xFFFD)) {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
