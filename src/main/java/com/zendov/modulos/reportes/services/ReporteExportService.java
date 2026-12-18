package com.zendov.modulos.reportes.services;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.formularios.entities.FormularioCampoEntity;
import com.zendov.modulos.formularios.enums.TipoCampoEnum;
import com.zendov.modulos.reportes.dtos.CatalogoReportesResponseDTO;
import com.zendov.modulos.reportes.dtos.ColumnaReporteDTO;
import com.zendov.modulos.reportes.dtos.DefinicionReporteDTO;
import com.zendov.modulos.reportes.dtos.FiltroReporteRequest;
import com.zendov.modulos.reportes.dtos.IndicadorReporteDTO;
import com.zendov.modulos.reportes.dtos.OpcionFiltroDTO;
import com.zendov.modulos.reportes.dtos.ReporteDataset;
import com.zendov.modulos.reportes.dtos.ReporteExportResult;
import com.zendov.modulos.reportes.dtos.ResolvedLogo;
import com.zendov.modulos.reportes.dtos.VistaPreviaReporteResponseDTO;
import com.zendov.modulos.reportes.enums.CategoriaReporteEnum;
import com.zendov.modulos.reportes.enums.FormatoReporteEnum;
import com.zendov.modulos.reportes.enums.TipoDatoColumnaEnum;
import com.zendov.modulos.reportes.enums.TipoReporteEnum;
import com.zendov.modulos.reportes.exporters.ReportePdfExporter;
import com.zendov.modulos.reportes.exporters.ReporteXlsxExporter;
import com.zendov.modulos.reportes.exporters.ReporteXmlExporter;
import com.zendov.modulos.reportes.repositories.ReporteExportQueryRepository;
import com.zendov.shared.services.CatalogoService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Orquestador de catálogo, vista previa paginada y exportación (PDF, XLSX, XML) de reportes.
 * No es @Transactional para evitar retener doble conexión HikariCP al delegar en TenantRunner.
 */
@Service
public class ReporteExportService {

    private static final String DYN_PREFIX = "dyn_";
    private static final DateTimeFormatter FECHA_HORA_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter ARCHIVO_FECHA_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private static final Set<String> CLAVES_SISTEMA_RESERVADAS = Set.of(
            "estadoGeneral", "fechaRegistro",
            "categoriaTarifa", "estadoPago", "codigoMoneda", "montoObjetivo", "totalAbonado", "saldoPendiente",
            "grupoNombre", "estadoGrupo",
            "hotelNombre", "habitacionNumero", "estadoHospedaje",
            "codigoViaje", "tipoTransporte", "estadoTransporte"
    );

    private static final Map<String, List<String>> ALIASES_RESPUESTAS = Map.of(
            "tipoDocumento", List.of("tipoDocumento", "tipo_documento"),
            "nroDocumento", List.of("nroDocumento", "nro_documento", "dni", "documento"),
            "nombres", List.of("nombres", "nombre_s", "nombre"),
            "apellidos", List.of("apellidos", "apellido"),
            "email", List.of("email", "correo_electronico", "correo"),
            "telefono", List.of("telefono", "numero_de_telefono", "celular"),
            "pais", List.of("pais", "pais_de_residencia", "paisResidencia", "country"),
            "fechaNacimiento", List.of("fechaNacimiento", "fecha_de_nacimiento", "fecha_nacimiento")
    );

    private static final TypeReference<Map<String, Object>> MAP_TYPE_REF = new TypeReference<>() {};

    private final EventoRepository eventoRepository;
    private final TenantRunner tenantRunner;
    private final ReporteExportQueryRepository queryRepository;
    private final ReportLogoResolverService logoResolverService;
    private final ReportePdfExporter pdfExporter;
    private final ReporteXlsxExporter xlsxExporter;
    private final ReporteXmlExporter xmlExporter;
    private final CatalogoService catalogoService;
    private final ObjectMapper objectMapper;

    @Autowired
    public ReporteExportService(
            EventoRepository eventoRepository,
            TenantRunner tenantRunner,
            ReporteExportQueryRepository queryRepository,
            ReportLogoResolverService logoResolverService,
            ReportePdfExporter pdfExporter,
            ReporteXlsxExporter xlsxExporter,
            ReporteXmlExporter xmlExporter,
            @Autowired(required = false) CatalogoService catalogoService,
            @Autowired(required = false) ObjectMapper objectMapper
    ) {
        this.eventoRepository = eventoRepository;
        this.tenantRunner = tenantRunner;
        this.queryRepository = queryRepository;
        this.logoResolverService = logoResolverService;
        this.pdfExporter = pdfExporter;
        this.xlsxExporter = xlsxExporter;
        this.xmlExporter = xmlExporter;
        this.catalogoService = catalogoService;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
    }

    public CatalogoReportesResponseDTO obtenerCatalogo(UUID eventoId) {
        EventoEntity evento = cargarEventoActivo(eventoId);

        return tenantRunner.runInTenant(evento.getTenantId(), () -> {
            Map<TipoReporteEnum, Long> conteos = queryRepository.contarRegistrosBase(
                    evento.isRequierePagos(),
                    evento.isRequiereCheckin()
            );
            List<FormularioCampoEntity> campos = queryRepository.listarCamposFormulario();
            List<OpcionFiltroDTO> grupos = evento.isRequiereGrupos() ? queryRepository.listarOpcionesGrupos() : List.of();
            List<OpcionFiltroDTO> hoteles = evento.isRequiereHoteles() ? queryRepository.listarOpcionesHoteles() : List.of();
            List<OpcionFiltroDTO> beneficios = evento.isRequiereCheckin() ? queryRepository.listarOpcionesBeneficios() : List.of();

            List<DefinicionReporteDTO> definiciones = new ArrayList<>();
            for (TipoReporteEnum tipo : TipoReporteEnum.values()) {
                if (!estaHabilitado(evento, tipo)) {
                    continue;
                }
                definiciones.add(new DefinicionReporteDTO(
                        tipo,
                        tipo.getTitulo(),
                        categoriaDe(tipo),
                        conteos.getOrDefault(tipo, 0L),
                        filtrosDe(evento, tipo),
                        columnasDe(evento, tipo, campos)
                ));
            }

            return new CatalogoReportesResponseDTO(
                    evento.getId(),
                    evento.getNombre(),
                    evento.getSlug(),
                    evento.getEstadoEvento(),
                    definiciones,
                    grupos,
                    hoteles,
                    beneficios
            );
        });
    }

    public VistaPreviaReporteResponseDTO obtenerVistaPrevia(
            UUID eventoId,
            TipoReporteEnum tipo,
            FiltroReporteRequest filtro,
            int page,
            int size
    ) {
        if (page < 0) {
            throw new BadRequestException("El parámetro 'page' debe ser mayor o igual a 0.");
        }
        if (size < 1 || size > 100) {
            throw new BadRequestException("El parámetro 'size' debe estar entre 1 y 100.");
        }

        EventoEntity evento = cargarEventoActivo(eventoId);
        validarModuloHabilitado(evento, tipo);
        FiltroReporteRequest filtroEfectivo = normalizarFiltro(filtro);

        return tenantRunner.runInTenant(evento.getTenantId(), () -> {
            List<FormularioCampoEntity> campos = requiereCamposFormulario(tipo)
                    ? queryRepository.listarCamposFormulario()
                    : List.of();
            List<ColumnaReporteDTO> todasColumnas = columnasDe(evento, tipo, campos);
            List<ColumnaReporteDTO> seleccionadas = resolverColumnasSeleccionadas(todasColumnas, filtroEfectivo.columnas());

            ResumenConsulta resumen = calcularResumen(evento, tipo, filtroEfectivo);
            int offset = page * size;
            List<Map<String, Object>> filas = consultarYMapearFilas(
                    evento, tipo, filtroEfectivo, seleccionadas, campos, offset, size);

            int totalPaginas = resumen.totalRegistros() == 0
                    ? 0
                    : (int) Math.ceil((double) resumen.totalRegistros() / size);

            return new VistaPreviaReporteResponseDTO(
                    tipo,
                    tipo.getTitulo(),
                    seleccionadas,
                    resumen.indicadores(),
                    filas,
                    page,
                    size,
                    resumen.totalRegistros(),
                    totalPaginas
            );
        });
    }

    public ReporteExportResult exportar(
            UUID eventoId,
            TipoReporteEnum tipo,
            FormatoReporteEnum formato,
            FiltroReporteRequest filtro
    ) {
        if (formato == null) {
            throw new BadRequestException("El formato de exportación es obligatorio.");
        }

        EventoEntity evento = cargarEventoActivo(eventoId);
        validarModuloHabilitado(evento, tipo);
        FiltroReporteRequest filtroEfectivo = normalizarFiltro(filtro);
        ResolvedLogo logo = logoResolverService.resolverLogoEvento(evento);

        ReporteDataset dataset = tenantRunner.runInTenant(evento.getTenantId(), () -> {
            List<FormularioCampoEntity> campos = requiereCamposFormulario(tipo)
                    ? queryRepository.listarCamposFormulario()
                    : List.of();
            List<ColumnaReporteDTO> todasColumnas = columnasDe(evento, tipo, campos);
            List<ColumnaReporteDTO> seleccionadas = resolverColumnasSeleccionadas(todasColumnas, filtroEfectivo.columnas());

            ResumenConsulta resumen = calcularResumen(evento, tipo, filtroEfectivo);
            List<Map<String, Object>> filas = consultarYMapearFilas(
                    evento, tipo, filtroEfectivo, seleccionadas, campos, null, null);
            Map<String, String> filtrosAplicados = construirFiltrosAplicados(filtroEfectivo);

            return new ReporteDataset(
                    evento.getId(),
                    evento.getNombre(),
                    evento.getSlug(),
                    tipo,
                    tipo.getTitulo(),
                    LocalDateTime.now(),
                    filtrosAplicados,
                    seleccionadas,
                    resumen.indicadores(),
                    filas,
                    resumen.totalRegistros(),
                    logo
            );
        });

        byte[] contenido = switch (formato) {
            case PDF -> pdfExporter.exportar(dataset);
            case XLSX -> xlsxExporter.exportar(dataset);
            case XML -> xmlExporter.exportar(dataset);
        };

        String nombreArchivo = construirNombreArchivo(evento.getSlug(), tipo, formato, dataset.generadoEn());
        return new ReporteExportResult(contenido, nombreArchivo, formato.getContentType());
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Validación de evento, módulos y columnas
    // ──────────────────────────────────────────────────────────────────────────

    private EventoEntity cargarEventoActivo(UUID eventoId) {
        return eventoRepository.findByIdAndActivoTrueWithConfiguration(eventoId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento no encontrado con ID: " + eventoId));
    }

    private void validarModuloHabilitado(EventoEntity evento, TipoReporteEnum tipo) {
        if (tipo == null) {
            throw new BadRequestException("El tipo de reporte es obligatorio.");
        }
        if (!estaHabilitado(evento, tipo)) {
            throw new BadRequestException("El reporte '" + tipo.getTitulo() + "' no está habilitado para este evento.");
        }
    }

    private boolean estaHabilitado(EventoEntity evento, TipoReporteEnum tipo) {
        return switch (tipo) {
            case ASISTENTES, CONSOLIDADO -> true;
            case PAGOS, MOVIMIENTOS -> evento.isRequierePagos();
            case CHECKIN -> evento.isRequiereCheckin();
            case GRUPOS -> evento.isRequiereGrupos();
            case HOTELES -> evento.isRequiereHoteles();
            case VIAJES -> evento.isRequiereViajes();
        };
    }

    private CategoriaReporteEnum categoriaDe(TipoReporteEnum tipo) {
        return switch (tipo) {
            case ASISTENTES, CONSOLIDADO -> CategoriaReporteEnum.GENERAL;
            case PAGOS, MOVIMIENTOS -> CategoriaReporteEnum.FINANZAS;
            case CHECKIN -> CategoriaReporteEnum.OPERACION;
            case GRUPOS, HOTELES, VIAJES -> CategoriaReporteEnum.LOGISTICA;
        };
    }

    private List<String> filtrosDe(EventoEntity evento, TipoReporteEnum tipo) {
        return switch (tipo) {
            case ASISTENTES -> List.of("search", "estadoGeneral", "fechas");
            case CONSOLIDADO -> {
                List<String> list = new ArrayList<>();
                list.add("search");
                list.add("estadoGeneral");
                if (evento.isRequierePagos()) {
                    list.add("estadoPago");
                }
                if (evento.isRequiereGrupos()) {
                    list.add("grupo");
                }
                if (evento.isRequiereHoteles()) {
                    list.add("hotel");
                }
                if (evento.isRequiereCheckin()) {
                    list.add("beneficio");
                }
                if (evento.isRequiereViajes()) {
                    list.add("medioTransporte");
                }
                list.add("fechas");
                yield list;
            }
            case PAGOS -> List.of("search", "estadoPago", "fechas");
            case MOVIMIENTOS -> List.of("search", "tipoTransaccion", "estadoTransaccion", "fechas");
            case CHECKIN -> List.of("search", "beneficio", "fechas");
            case GRUPOS -> List.of("search", "grupo");
            case HOTELES -> List.of("search", "hotel");
            case VIAJES -> List.of("search", "medioTransporte", "fechas");
        };
    }

    private boolean requiereCamposFormulario(TipoReporteEnum tipo) {
        return tipo == TipoReporteEnum.ASISTENTES || tipo == TipoReporteEnum.CONSOLIDADO;
    }

    private FiltroReporteRequest normalizarFiltro(FiltroReporteRequest filtro) {
        if (filtro == null) {
            return new FiltroReporteRequest(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
        }
        return filtro;
    }

    private List<ColumnaReporteDTO> resolverColumnasSeleccionadas(
            List<ColumnaReporteDTO> disponibles,
            List<String> solicitadas
    ) {
        if (solicitadas == null || solicitadas.isEmpty()) {
            List<ColumnaReporteDTO> defaults = disponibles.stream()
                    .filter(ColumnaReporteDTO::defaultVisible)
                    .toList();
            return defaults.isEmpty() ? disponibles : defaults;
        }

        Set<String> solicitadasSet = new LinkedHashSet<>();
        for (String col : solicitadas) {
            if (col != null && !col.isBlank()) {
                solicitadasSet.add(col.trim());
            }
        }
        if (solicitadasSet.isEmpty()) {
            List<ColumnaReporteDTO> defaults = disponibles.stream()
                    .filter(ColumnaReporteDTO::defaultVisible)
                    .toList();
            return defaults.isEmpty() ? disponibles : defaults;
        }

        Map<String, ColumnaReporteDTO> indice = new LinkedHashMap<>();
        for (ColumnaReporteDTO col : disponibles) {
            indice.put(col.key(), col);
        }
        for (String key : solicitadasSet) {
            if (!indice.containsKey(key)) {
                throw new BadRequestException("Columna no válida para este reporte: " + key);
            }
        }

        return disponibles.stream()
                .filter(c -> solicitadasSet.contains(c.key()))
                .toList();
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Definición de columnas (100% dinámicas para ASISTENTES / CONSOLIDADO)
    // ──────────────────────────────────────────────────────────────────────────

    private List<ColumnaReporteDTO> columnasDe(
            EventoEntity evento,
            TipoReporteEnum tipo,
            List<FormularioCampoEntity> campos
    ) {
        return switch (tipo) {
            case ASISTENTES -> columnasAsistentes(campos);
            case CONSOLIDADO -> columnasConsolidado(evento, campos);
            case PAGOS -> List.of(
                    col("nombreCompleto", "Asistente", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("nroDocumento", "Documento", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("categoriaTarifa", "Tarifa", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("estadoPago", "Estado pago", true, "left", TipoDatoColumnaEnum.ESTADO),
                    col("codigoMoneda", "Moneda", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("montoObjetivo", "Monto objetivo", true, "right", TipoDatoColumnaEnum.MONEDA),
                    col("totalAbonado", "Total abonado", true, "right", TipoDatoColumnaEnum.MONEDA),
                    col("saldoPendiente", "Saldo pendiente", true, "right", TipoDatoColumnaEnum.MONEDA),
                    col("cantidadPagos", "Abonos", true, "right", TipoDatoColumnaEnum.NUMERO),
                    col("ultimoPago", "Último movimiento", false, "left", TipoDatoColumnaEnum.FECHA)
            );
            case MOVIMIENTOS -> List.of(
                    col("fechaRegistro", "Fecha", true, "left", TipoDatoColumnaEnum.FECHA),
                    col("nombreCompleto", "Asistente", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("nroDocumento", "Documento", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("tipo", "Tipo", true, "left", TipoDatoColumnaEnum.ESTADO),
                    col("estado", "Estado", true, "left", TipoDatoColumnaEnum.ESTADO),
                    col("canalPago", "Canal / Entidad", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("metodoPago", "Método", false, "left", TipoDatoColumnaEnum.TEXTO),
                    col("numeroOperacion", "Nro. operación", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("codigoMoneda", "Moneda", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("monto", "Monto", true, "right", TipoDatoColumnaEnum.MONEDA),
                    col("notas", "Notas", false, "left", TipoDatoColumnaEnum.TEXTO)
            );
            case CHECKIN -> List.of(
                    col("fechaEscaneo", "Fecha escaneo", true, "left", TipoDatoColumnaEnum.FECHA),
                    col("nombreCompleto", "Asistente", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("nroDocumento", "Documento", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("beneficioNombre", "Beneficio", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("estadoEscaneo", "Estado", true, "left", TipoDatoColumnaEnum.ESTADO),
                    col("staffNombre", "Staff", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("deviceId", "Dispositivo", false, "left", TipoDatoColumnaEnum.TEXTO)
            );
            case GRUPOS -> List.of(
                    col("nombreCompleto", "Asistente", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("nroDocumento", "Documento", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("estadoGrupo", "Estado grupo", true, "left", TipoDatoColumnaEnum.ESTADO),
                    col("grupoNombre", "Grupo", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("maestroNombre", "Encargado / Líder", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("grupoGenero", "Género grupo", false, "left", TipoDatoColumnaEnum.TEXTO),
                    col("rangoEdad", "Rango edad", false, "left", TipoDatoColumnaEnum.TEXTO),
                    col("capacidadMax", "Capacidad", false, "right", TipoDatoColumnaEnum.NUMERO)
            );
            case HOTELES -> List.of(
                    col("nombreCompleto", "Asistente", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("nroDocumento", "Documento", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("estadoHospedaje", "Estado hospedaje", true, "left", TipoDatoColumnaEnum.ESTADO),
                    col("hotelNombre", "Hotel", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("hotelDireccion", "Dirección", false, "left", TipoDatoColumnaEnum.TEXTO),
                    col("habitacionNumero", "Habitación", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("habitacionTipo", "Tipo", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("capacidadMax", "Capacidad", false, "right", TipoDatoColumnaEnum.NUMERO)
            );
            case VIAJES -> List.of(
                    col("nombreCompleto", "Asistente", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("nroDocumento", "Documento", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("codigoViaje", "Código viaje", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("estadoTransporte", "Estado transporte", true, "left", TipoDatoColumnaEnum.ESTADO),
                    col("tipoTransporte", "Medio", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("empresaTransporte", "Empresa", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("nroVuelo", "Nro. vuelo", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("lugarLlegada", "Lugar llegada", true, "left", TipoDatoColumnaEnum.TEXTO),
                    col("fechaLlegada", "Fecha llegada", true, "left", TipoDatoColumnaEnum.FECHA),
                    col("fechaIda", "Fecha retorno", false, "left", TipoDatoColumnaEnum.FECHA)
            );
        };
    }

    private List<ColumnaReporteDTO> columnasAsistentes(List<FormularioCampoEntity> campos) {
        List<ColumnaReporteDTO> cols = construirColumnasDesdeFormulario(campos);
        cols.add(col("estadoGeneral", "Estado", true, "left", TipoDatoColumnaEnum.ESTADO));
        cols.add(col("fechaRegistro", "Fecha registro", true, "left", TipoDatoColumnaEnum.FECHA));
        return cols;
    }

    private List<ColumnaReporteDTO> columnasConsolidado(EventoEntity evento, List<FormularioCampoEntity> campos) {
        List<ColumnaReporteDTO> cols = new ArrayList<>(columnasAsistentes(campos));
        if (evento.isRequierePagos()) {
            cols.add(col("categoriaTarifa", "Tarifa", true, "left", TipoDatoColumnaEnum.TEXTO));
            cols.add(col("estadoPago", "Estado pago", true, "left", TipoDatoColumnaEnum.ESTADO));
            cols.add(col("codigoMoneda", "Moneda", false, "left", TipoDatoColumnaEnum.TEXTO));
            cols.add(col("montoObjetivo", "Monto objetivo", false, "right", TipoDatoColumnaEnum.MONEDA));
            cols.add(col("totalAbonado", "Total abonado", true, "right", TipoDatoColumnaEnum.MONEDA));
            cols.add(col("saldoPendiente", "Saldo pendiente", false, "right", TipoDatoColumnaEnum.MONEDA));
        }
        if (evento.isRequiereGrupos()) {
            cols.add(col("grupoNombre", "Grupo", true, "left", TipoDatoColumnaEnum.TEXTO));
            cols.add(col("estadoGrupo", "Estado grupo", false, "left", TipoDatoColumnaEnum.ESTADO));
        }
        if (evento.isRequiereHoteles()) {
            cols.add(col("hotelNombre", "Hotel", true, "left", TipoDatoColumnaEnum.TEXTO));
            cols.add(col("habitacionNumero", "Habitación", true, "left", TipoDatoColumnaEnum.TEXTO));
            cols.add(col("estadoHospedaje", "Estado hospedaje", false, "left", TipoDatoColumnaEnum.ESTADO));
        }
        if (evento.isRequiereViajes()) {
            cols.add(col("codigoViaje", "Código viaje", false, "left", TipoDatoColumnaEnum.TEXTO));
            cols.add(col("tipoTransporte", "Medio transporte", false, "left", TipoDatoColumnaEnum.TEXTO));
            cols.add(col("estadoTransporte", "Estado transporte", false, "left", TipoDatoColumnaEnum.ESTADO));
        }
        if (evento.isRequiereCheckin()) {
            cols.add(col("totalEscaneos", "Check-Ins", true, "right", TipoDatoColumnaEnum.NUMERO));
            cols.add(col("ultimoEscaneo", "Último check-in", false, "left", TipoDatoColumnaEnum.FECHA));
        }
        return cols;
    }

    private List<ColumnaReporteDTO> construirColumnasDesdeFormulario(List<FormularioCampoEntity> campos) {
        List<ColumnaReporteDTO> cols = new ArrayList<>();
        if (campos == null || campos.isEmpty()) {
            return cols;
        }

        Set<String> registradas = new HashSet<>();
        for (FormularioCampoEntity campo : campos) {
            if (campo.getTipo() == TipoCampoEnum.VIAJE_MODULE) {
                continue;
            }
            String llave = campo.getLlave();
            if (llave == null || llave.isBlank()) {
                continue;
            }
            String trimmedLlave = llave.trim();

            if (esCampoDocumento(campo)) {
                if (registradas.add("tipoDocumento")) {
                    cols.add(new ColumnaReporteDTO(
                            "tipoDocumento",
                            "Tipo de Documento",
                            false,
                            "left",
                            TipoDatoColumnaEnum.TEXTO,
                            true
                    ));
                }
                if (registradas.add("nroDocumento")) {
                    cols.add(new ColumnaReporteDTO(
                            "nroDocumento",
                            "Número de Documento",
                            true,
                            "left",
                            TipoDatoColumnaEnum.TEXTO,
                            true
                    ));
                }
                continue;
            }

            String keyColumna = CLAVES_SISTEMA_RESERVADAS.contains(trimmedLlave)
                    ? DYN_PREFIX + trimmedLlave
                    : trimmedLlave;

            if (!registradas.add(keyColumna)) {
                continue;
            }

            TipoDatoColumnaEnum tipoDato = switch (campo.getTipo()) {
                case NUMBER, SCALE -> TipoDatoColumnaEnum.NUMERO;
                case DATE, DATETIME -> TipoDatoColumnaEnum.FECHA;
                default -> TipoDatoColumnaEnum.TEXTO;
            };
            String align = tipoDato == TipoDatoColumnaEnum.NUMERO ? "right" : "left";
            boolean defaultVisible = campo.getTipo() != TipoCampoEnum.PARAGRAPH
                    && campo.getTipo() != TipoCampoEnum.FILE;
            String etiqueta = (campo.getEtiqueta() != null && !campo.getEtiqueta().isBlank())
                    ? campo.getEtiqueta().trim()
                    : trimmedLlave;

            cols.add(new ColumnaReporteDTO(
                    keyColumna,
                    etiqueta,
                    defaultVisible,
                    align,
                    tipoDato,
                    true
            ));
        }
        return cols;
    }

    private boolean esCampoDocumento(FormularioCampoEntity campo) {
        if (campo.getTipo() == TipoCampoEnum.DOCUMENTO) {
            return true;
        }
        JsonNode reglas = campo.getReglasValidacion();
        return reglas != null && "DOCUMENTO".equalsIgnoreCase(reglas.path("dataSource").asText(""));
    }

    private boolean esCampoPais(String colKey, FormularioCampoEntity campoMeta) {
        if (campoMeta != null && campoMeta.getReglasValidacion() != null) {
            String ds = campoMeta.getReglasValidacion().path("dataSource").asText("");
            if ("COUNTRIES".equalsIgnoreCase(ds)) {
                return true;
            }
        }
        String rawKey = colKey.startsWith(DYN_PREFIX) ? colKey.substring(DYN_PREFIX.length()) : colKey;
        String lower = rawKey.toLowerCase(Locale.ROOT);
        return lower.equals("pais")
                || lower.equals("país")
                || lower.equals("country")
                || lower.startsWith("pais_")
                || lower.startsWith("paisresidencia");
    }

    private ColumnaReporteDTO col(
            String key,
            String label,
            boolean defaultVisible,
            String align,
            TipoDatoColumnaEnum tipoDato
    ) {
        return new ColumnaReporteDTO(key, label, defaultVisible, align, tipoDato, false);
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Resumen e indicadores globales filtrados
    // ──────────────────────────────────────────────────────────────────────────

    private ResumenConsulta calcularResumen(
            EventoEntity evento,
            TipoReporteEnum tipo,
            FiltroReporteRequest filtro
    ) {
        return switch (tipo) {
            case ASISTENTES, CONSOLIDADO -> {
                Object[] r = queryRepository.resumirParticipantes(
                        filtro,
                        evento.isRequierePagos(),
                        evento.isRequiereGrupos(),
                        evento.isRequiereHoteles(),
                        evento.isRequiereCheckin(),
                        evento.isRequiereViajes()
                );
                long total = toLong(r[0]);
                List<IndicadorReporteDTO> kpis = List.of(
                        new IndicadorReporteDTO("total", "Total asistentes", String.valueOf(total)),
                        new IndicadorReporteDTO("confirmados", "Confirmados", String.valueOf(toLong(r[1]))),
                        new IndicadorReporteDTO("completados", "Completados", String.valueOf(toLong(r[2]))),
                        new IndicadorReporteDTO("inscritos", "Inscritos", String.valueOf(toLong(r[3])))
                );
                yield new ResumenConsulta(total, kpis);
            }
            case PAGOS -> {
                Object[] r = queryRepository.resumirPagos(filtro);
                List<Object[]> monedas = queryRepository.resumirTotalesPagosPorMoneda(filtro);
                long total = toLong(r[0]);
                List<IndicadorReporteDTO> kpis = List.of(
                        new IndicadorReporteDTO("total", "Cuentas", String.valueOf(total)),
                        new IndicadorReporteDTO("sinTarifa", "Sin tarifa", String.valueOf(toLong(r[1]))),
                        new IndicadorReporteDTO("pendientes", "Pendientes", String.valueOf(toLong(r[2]))),
                        new IndicadorReporteDTO("completados", "Completadas", String.valueOf(toLong(r[3]))),
                        new IndicadorReporteDTO("abonado", "Total abonado", formatearTotalesPorMoneda(monedas, 1)),
                        new IndicadorReporteDTO("saldo", "Saldo pendiente", formatearTotalesPorMoneda(monedas, 2))
                );
                yield new ResumenConsulta(total, kpis);
            }
            case MOVIMIENTOS -> {
                Object[] r = queryRepository.resumirMovimientos(filtro);
                List<Object[]> monedas = queryRepository.resumirMontoMovimientosPorMoneda(filtro);
                long total = toLong(r[0]);
                List<IndicadorReporteDTO> kpis = List.of(
                        new IndicadorReporteDTO("total", "Movimientos", String.valueOf(total)),
                        new IndicadorReporteDTO("activas", "Activos", String.valueOf(toLong(r[1]))),
                        new IndicadorReporteDTO("anuladas", "Anulados", String.valueOf(toLong(r[2]))),
                        new IndicadorReporteDTO("monto", "Neto activo", formatearTotalesPorMoneda(monedas, 1))
                );
                yield new ResumenConsulta(total, kpis);
            }
            case CHECKIN -> {
                Object[] r = queryRepository.resumirCheckin(filtro);
                long total = toLong(r[0]);
                List<IndicadorReporteDTO> kpis = List.of(
                        new IndicadorReporteDTO("total", "Escaneos", String.valueOf(total)),
                        new IndicadorReporteDTO("validos", "Válidos", String.valueOf(toLong(r[1]))),
                        new IndicadorReporteDTO("beneficios", "Beneficios", String.valueOf(toLong(r[2]))),
                        new IndicadorReporteDTO("unicos", "Asistentes únicos", String.valueOf(toLong(r[3])))
                );
                yield new ResumenConsulta(total, kpis);
            }
            case GRUPOS -> {
                Object[] r = queryRepository.resumirGrupos(filtro);
                long total = toLong(r[0]);
                List<IndicadorReporteDTO> kpis = List.of(
                        new IndicadorReporteDTO("total", "Registros", String.valueOf(total)),
                        new IndicadorReporteDTO("asignados", "Asignados", String.valueOf(toLong(r[1]))),
                        new IndicadorReporteDTO("sinGrupo", "Sin grupo", String.valueOf(toLong(r[2]))),
                        new IndicadorReporteDTO("grupos", "Grupos", String.valueOf(toLong(r[3])))
                );
                yield new ResumenConsulta(total, kpis);
            }
            case HOTELES -> {
                Object[] r = queryRepository.resumirHoteles(filtro);
                long total = toLong(r[0]);
                List<IndicadorReporteDTO> kpis = List.of(
                        new IndicadorReporteDTO("total", "Registros", String.valueOf(total)),
                        new IndicadorReporteDTO("asignados", "Asignados", String.valueOf(toLong(r[1]))),
                        new IndicadorReporteDTO("sinHabitacion", "Sin habitación", String.valueOf(toLong(r[2]))),
                        new IndicadorReporteDTO("hoteles", "Hoteles", String.valueOf(toLong(r[3])))
                );
                yield new ResumenConsulta(total, kpis);
            }
            case VIAJES -> {
                Object[] r = queryRepository.resumirViajes(filtro);
                long total = toLong(r[0]);
                List<IndicadorReporteDTO> kpis = List.of(
                        new IndicadorReporteDTO("total", "Registros", String.valueOf(total)),
                        new IndicadorReporteDTO("aereo", "Aéreo", String.valueOf(toLong(r[1]))),
                        new IndicadorReporteDTO("terrestre", "Terrestre", String.valueOf(toLong(r[2]))),
                        new IndicadorReporteDTO("independiente", "Independiente", String.valueOf(toLong(r[3])))
                );
                yield new ResumenConsulta(total, kpis);
            }
        };
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Mapeo de filas
    // ──────────────────────────────────────────────────────────────────────────

    private List<Map<String, Object>> consultarYMapearFilas(
            EventoEntity evento,
            TipoReporteEnum tipo,
            FiltroReporteRequest filtro,
            List<ColumnaReporteDTO> columnas,
            List<FormularioCampoEntity> campos,
            Integer offset,
            Integer limit
    ) {
        return switch (tipo) {
            case ASISTENTES, CONSOLIDADO -> mapearParticipantes(
                    evento,
                    queryRepository.consultarParticipantes(
                            filtro,
                            evento.isRequierePagos(),
                            evento.isRequiereGrupos(),
                            evento.isRequiereHoteles(),
                            evento.isRequiereCheckin(),
                            evento.isRequiereViajes(),
                            offset,
                            limit
                    ),
                    columnas,
                    campos
            );
            case PAGOS -> mapearPagos(queryRepository.consultarPagos(filtro, offset, limit), columnas);
            case MOVIMIENTOS -> mapearMovimientos(queryRepository.consultarMovimientos(filtro, offset, limit), columnas);
            case CHECKIN -> mapearCheckin(queryRepository.consultarCheckin(filtro, offset, limit), columnas);
            case GRUPOS -> mapearGrupos(queryRepository.consultarGrupos(filtro, offset, limit), columnas);
            case HOTELES -> mapearHoteles(queryRepository.consultarHoteles(filtro, offset, limit), columnas);
            case VIAJES -> mapearViajes(queryRepository.consultarViajes(filtro, offset, limit), columnas);
        };
    }

    private List<Map<String, Object>> mapearParticipantes(
            EventoEntity evento,
            List<Object[]> rows,
            List<ColumnaReporteDTO> columnas,
            List<FormularioCampoEntity> campos
    ) {
        Map<String, FormularioCampoEntity> camposPorLlave = new HashMap<>();
        if (campos != null) {
            for (FormularioCampoEntity campo : campos) {
                if (campo.getLlave() != null) {
                    camposPorLlave.put(campo.getLlave().trim(), campo);
                }
            }
        }

        List<Map<String, Object>> result = new ArrayList<>(rows.size());
        for (Object[] r : rows) {
            Map<String, Object> full = new LinkedHashMap<>();
            full.put("estadoGeneral", asText(r[1]));
            full.put("fechaRegistro", formatTimestamp(r[2]));

            if (evento.isRequierePagos()) {
                full.put("categoriaTarifa", asText(r[4]));
                full.put("estadoPago", asText(r[5]));
                full.put("montoObjetivo", toDecimal(r[6]));
                full.put("totalAbonado", toDecimal(r[7]));
                full.put("saldoPendiente", toDecimal(r[8]));
                full.put("codigoMoneda", asText(r[9]));
            }
            if (evento.isRequiereGrupos()) {
                full.put("grupoNombre", asText(r[10]));
                full.put("estadoGrupo", asText(r[11]));
            }
            if (evento.isRequiereHoteles()) {
                full.put("hotelNombre", asText(r[12]));
                full.put("habitacionNumero", asText(r[13]));
                full.put("estadoHospedaje", asText(r[14]));
            }
            if (evento.isRequiereViajes()) {
                full.put("codigoViaje", asText(r[15]));
                full.put("tipoTransporte", asText(r[16]));
                full.put("estadoTransporte", asText(r[17]));
            }
            if (evento.isRequiereCheckin()) {
                full.put("totalEscaneos", toLong(r[18]));
                full.put("ultimoEscaneo", formatTimestamp(r[19]));
            }

            Map<String, Object> dynMap = parsearJsonMap(asText(r[3]));
            for (ColumnaReporteDTO col : columnas) {
                if (!col.dinamica()) {
                    continue;
                }
                String rawKey = col.key().startsWith(DYN_PREFIX)
                        ? col.key().substring(DYN_PREFIX.length())
                        : col.key();
                Object rawVal = resolverValorDinamico(dynMap, rawKey);
                Object formatted = formatearValorDinamico(rawVal);

                FormularioCampoEntity campoMeta = camposPorLlave.get(rawKey);
                if (formatted instanceof String strVal && esCampoPais(col.key(), campoMeta)) {
                    formatted = traducirPais(strVal);
                }
                full.put(col.key(), formatted);
            }

            result.add(proyectarColumnas(full, columnas));
        }
        return result;
    }

    private Object resolverValorDinamico(Map<String, Object> dynMap, String llave) {
        if (dynMap == null || dynMap.isEmpty()) {
            return null;
        }
        if (dynMap.containsKey(llave)) {
            return dynMap.get(llave);
        }
        List<String> aliases = ALIASES_RESPUESTAS.get(llave);
        if (aliases != null) {
            for (String alias : aliases) {
                if (dynMap.containsKey(alias) && dynMap.get(alias) != null) {
                    return dynMap.get(alias);
                }
            }
        }
        return null;
    }

    private List<Map<String, Object>> mapearPagos(List<Object[]> rows, List<ColumnaReporteDTO> columnas) {
        List<Map<String, Object>> result = new ArrayList<>(rows.size());
        for (Object[] r : rows) {
            Map<String, Object> full = new LinkedHashMap<>();
            full.put("nombreCompleto", asText(r[0]));
            full.put("nroDocumento", asText(r[1]));
            full.put("categoriaTarifa", asText(r[2]));
            full.put("estadoPago", asText(r[3]));
            full.put("codigoMoneda", asText(r[4]));
            full.put("montoObjetivo", toDecimal(r[5]));
            full.put("totalAbonado", toDecimal(r[6]));
            full.put("saldoPendiente", toDecimal(r[7]));
            full.put("cantidadPagos", toLong(r[8]));
            full.put("ultimoPago", formatTimestamp(r[9]));
            result.add(proyectarColumnas(full, columnas));
        }
        return result;
    }

    private List<Map<String, Object>> mapearMovimientos(List<Object[]> rows, List<ColumnaReporteDTO> columnas) {
        List<Map<String, Object>> result = new ArrayList<>(rows.size());
        for (Object[] r : rows) {
            Map<String, Object> full = new LinkedHashMap<>();
            full.put("fechaRegistro", formatTimestamp(r[0]));
            full.put("nombreCompleto", asText(r[1]));
            full.put("nroDocumento", asText(r[2]));
            full.put("tipo", asText(r[3]));
            full.put("estado", asText(r[4]));
            full.put("canalPago", asText(r[5]));
            full.put("metodoPago", asText(r[6]));
            full.put("numeroOperacion", asText(r[7]));
            full.put("codigoMoneda", asText(r[8]));
            full.put("monto", toDecimal(r[9]));
            full.put("notas", asText(r[10]));
            result.add(proyectarColumnas(full, columnas));
        }
        return result;
    }

    private List<Map<String, Object>> mapearCheckin(List<Object[]> rows, List<ColumnaReporteDTO> columnas) {
        List<Map<String, Object>> result = new ArrayList<>(rows.size());
        for (Object[] r : rows) {
            Map<String, Object> full = new LinkedHashMap<>();
            full.put("fechaEscaneo", formatTimestamp(r[0]));
            full.put("nombreCompleto", asText(r[1]));
            full.put("nroDocumento", asText(r[2]));
            full.put("beneficioNombre", asText(r[3]));
            full.put("estadoEscaneo", asText(r[4]));
            full.put("staffNombre", asText(r[5]));
            full.put("deviceId", asText(r[6]));
            result.add(proyectarColumnas(full, columnas));
        }
        return result;
    }

    private List<Map<String, Object>> mapearGrupos(List<Object[]> rows, List<ColumnaReporteDTO> columnas) {
        List<Map<String, Object>> result = new ArrayList<>(rows.size());
        for (Object[] r : rows) {
            Map<String, Object> full = new LinkedHashMap<>();
            full.put("nombreCompleto", asText(r[0]));
            full.put("nroDocumento", asText(r[1]));
            full.put("estadoGrupo", asText(r[2]));
            full.put("grupoNombre", asText(r[3]));
            full.put("maestroNombre", asText(r[4]));
            full.put("grupoGenero", asText(r[5]));
            full.put("rangoEdad", asText(r[6]));
            full.put("capacidadMax", r[7] instanceof Number n ? n.intValue() : null);
            result.add(proyectarColumnas(full, columnas));
        }
        return result;
    }

    private List<Map<String, Object>> mapearHoteles(List<Object[]> rows, List<ColumnaReporteDTO> columnas) {
        List<Map<String, Object>> result = new ArrayList<>(rows.size());
        for (Object[] r : rows) {
            Map<String, Object> full = new LinkedHashMap<>();
            full.put("nombreCompleto", asText(r[0]));
            full.put("nroDocumento", asText(r[1]));
            full.put("estadoHospedaje", asText(r[2]));
            full.put("hotelNombre", asText(r[3]));
            full.put("hotelDireccion", asText(r[4]));
            full.put("habitacionNumero", asText(r[5]));
            full.put("habitacionTipo", asText(r[6]));
            full.put("capacidadMax", r[7] instanceof Number n ? n.intValue() : null);
            result.add(proyectarColumnas(full, columnas));
        }
        return result;
    }

    private List<Map<String, Object>> mapearViajes(List<Object[]> rows, List<ColumnaReporteDTO> columnas) {
        List<Map<String, Object>> result = new ArrayList<>(rows.size());
        for (Object[] r : rows) {
            Map<String, Object> full = new LinkedHashMap<>();
            full.put("nombreCompleto", asText(r[0]));
            full.put("nroDocumento", asText(r[1]));
            full.put("codigoViaje", asText(r[2]));
            full.put("estadoTransporte", asText(r[3]));
            full.put("tipoTransporte", asText(r[4]));
            full.put("empresaTransporte", asText(r[5]));
            full.put("nroVuelo", asText(r[6]));
            full.put("lugarLlegada", asText(r[7]));
            full.put("fechaLlegada", formatTimestamp(r[8]));
            full.put("fechaIda", formatTimestamp(r[9]));
            result.add(proyectarColumnas(full, columnas));
        }
        return result;
    }

    private Map<String, Object> proyectarColumnas(Map<String, Object> full, List<ColumnaReporteDTO> columnas) {
        Map<String, Object> projected = new LinkedHashMap<>(columnas.size());
        for (ColumnaReporteDTO col : columnas) {
            projected.put(col.key(), full.get(col.key()));
        }
        return projected;
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Utilidades de formato y metadatos
    // ──────────────────────────────────────────────────────────────────────────

    private Map<String, String> construirFiltrosAplicados(FiltroReporteRequest f) {
        Map<String, String> map = new LinkedHashMap<>();
        if (f.search() != null && !f.search().isBlank()) {
            map.put("Búsqueda", f.search().trim());
        }
        if (f.estadosGenerales() != null && !f.estadosGenerales().isEmpty()) {
            List<String> generalesDesc = f.estadosGenerales().stream()
                    .filter(e -> e != null)
                    .map(Enum::name)
                    .distinct()
                    .toList();
            if (!generalesDesc.isEmpty()) {
                map.put("Estado general", String.join(", ", generalesDesc));
            }
        }
        List<String> pagosDesc = new ArrayList<>();
        if (f.estadosPago() != null) {
            f.estadosPago().stream()
                    .filter(e -> e != null)
                    .map(Enum::name)
                    .distinct()
                    .forEach(pagosDesc::add);
        }
        if (Boolean.TRUE.equals(f.sinTarifa())) {
            pagosDesc.add("Sin tarifa");
        }
        if (!pagosDesc.isEmpty()) {
            map.put("Estado pago", String.join(", ", pagosDesc));
        }
        if (f.tipoTransaccion() != null) {
            map.put("Tipo movimiento", f.tipoTransaccion().name());
        }
        if (f.estadoTransaccion() != null) {
            map.put("Estado movimiento", f.estadoTransaccion().name());
        }
        if (Boolean.TRUE.equals(f.sinGrupo())) {
            map.put("Grupo", "Sin grupo");
        } else if (f.grupoId() != null) {
            map.put("Grupo", f.grupoId().toString());
        }
        if (Boolean.TRUE.equals(f.sinHabitacion())) {
            map.put("Hotel", "Sin habitación");
        } else if (f.hotelId() != null) {
            map.put("Hotel", f.hotelId().toString());
        }
        if (f.beneficioId() != null) {
            map.put("Beneficio", f.beneficioId().toString());
        }
        if (f.medioTransporte() != null) {
            map.put("Medio transporte", f.medioTransporte().name());
        }
        if (f.fechaDesde() != null) {
            map.put("Desde", f.fechaDesde().toString());
        }
        if (f.fechaHasta() != null) {
            map.put("Hasta", f.fechaHasta().toString());
        }
        return map;
    }

    private String construirNombreArchivo(
            String slug,
            TipoReporteEnum tipo,
            FormatoReporteEnum formato,
            LocalDateTime generadoEn
    ) {
        String baseSlug = sanitizarSegmento(slug != null && !slug.isBlank() ? slug : "evento");
        String baseTipo = sanitizarSegmento(tipo.name().toLowerCase(Locale.ROOT));
        String fecha = generadoEn.format(ARCHIVO_FECHA_FMT);
        return "reporte-" + baseSlug + "-" + baseTipo + "-" + fecha + "." + formato.getExtension();
    }

    private String sanitizarSegmento(String value) {
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9-]+", "-")
                .replaceAll("^-+|-+$", "");
        return normalized.isBlank() ? "reporte" : normalized;
    }

    private String traducirPais(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        if (catalogoService == null) {
            return valor;
        }
        return catalogoService.buscarPais(valor)
                .map(CatalogoService.Pais::nombreEs)
                .orElse(valor);
    }

    private Map<String, Object> parsearJsonMap(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyMap();
        }
        try {
            return objectMapper.readValue(json, MAP_TYPE_REF);
        } catch (Exception ignored) {
            return Collections.emptyMap();
        }
    }

    private Object formatearValorDinamico(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Collection<?> col) {
            List<String> items = col.stream()
                    .filter(item -> item != null && !String.valueOf(item).isBlank())
                    .map(String::valueOf)
                    .toList();
            return items.isEmpty() ? null : String.join(", ", items);
        }
        if (value instanceof Map<?, ?> map) {
            if (map.isEmpty()) {
                return null;
            }
            List<String> pairs = new ArrayList<>();
            map.forEach((k, v) -> {
                if (v != null && !String.valueOf(v).isBlank()) {
                    pairs.add(k + ": " + v);
                }
            });
            return pairs.isEmpty() ? null : String.join(" | ", pairs);
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }

    private String formatearTotalesPorMoneda(List<Object[]> rows, int valueIndex) {
        if (rows == null || rows.isEmpty()) {
            return "0.00";
        }
        List<String> parts = new ArrayList<>(rows.size());
        for (Object[] r : rows) {
            String moneda = asText(r[0]);
            BigDecimal monto = toDecimal(r[valueIndex]);
            if (monto == null) {
                monto = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            }
            String prefix = (moneda != null && !moneda.isBlank()) ? moneda + " " : "";
            parts.add(prefix + String.format(Locale.US, "%,.2f", monto));
        }
        return String.join(" · ", parts);
    }

    private String formatTimestamp(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Timestamp ts) {
            return ts.toLocalDateTime().format(FECHA_HORA_FMT);
        }
        if (value instanceof LocalDateTime ldt) {
            return ldt.format(FECHA_HORA_FMT);
        }
        if (value instanceof LocalDate ld) {
            return ld.toString();
        }
        String s = String.valueOf(value).trim();
        return s.isEmpty() ? null : s;
    }

    private BigDecimal toDecimal(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal bd) {
            return bd.setScale(2, RoundingMode.HALF_UP);
        }
        if (value instanceof Number n) {
            return BigDecimal.valueOf(n.doubleValue()).setScale(2, RoundingMode.HALF_UP);
        }
        try {
            return new BigDecimal(String.valueOf(value).trim()).setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private long toLong(Object value) {
        return value instanceof Number n ? n.longValue() : 0L;
    }

    private String asText(Object value) {
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }

    private record ResumenConsulta(long totalRegistros, List<IndicadorReporteDTO> indicadores) {
    }
}
