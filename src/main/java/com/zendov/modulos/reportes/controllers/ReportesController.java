package com.zendov.modulos.reportes.controllers;

import com.zendov.core.config.ApiRoutes;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.pagos.enums.EstadoTransaccionEnum;
import com.zendov.modulos.pagos.enums.TipoTransaccionEnum;
import com.zendov.modulos.reportes.dtos.CatalogoReportesResponseDTO;
import com.zendov.modulos.reportes.dtos.DashboardResponse;
import com.zendov.modulos.reportes.dtos.FiltroReporteRequest;
import com.zendov.modulos.reportes.dtos.ReporteExportResult;
import com.zendov.modulos.reportes.dtos.VistaPreviaReporteResponseDTO;
import com.zendov.modulos.reportes.enums.FormatoReporteEnum;
import com.zendov.modulos.reportes.enums.TipoReporteEnum;
import com.zendov.modulos.reportes.services.ReporteExportService;
import com.zendov.modulos.reportes.services.ReportesService;
import com.zendov.modulos.viajes.enums.MedTransporteEnum;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.EstadoPagoEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/reportes")
public class ReportesController {

    private final ReportesService reportesService;
    private final ReporteExportService reporteExportService;
    private final TenantOwnershipGuard tenantOwnershipGuard;

    @Autowired
    public ReportesController(
            ReportesService reportesService,
            ReporteExportService reporteExportService,
            TenantOwnershipGuard tenantOwnershipGuard
    ) {
        this.reportesService = reportesService;
        this.reporteExportService = reporteExportService;
        this.tenantOwnershipGuard = tenantOwnershipGuard;
    }

    public ReportesController(
            ReportesService reportesService,
            TenantOwnershipGuard tenantOwnershipGuard
    ) {
        this(reportesService, null, tenantOwnershipGuard);
    }

    @GetMapping("/dashboard/{eventoId}")
    public ResponseEntity<DashboardResponse> obtenerDashboard(@PathVariable UUID eventoId) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(eventoId);
        DashboardResponse response = reportesService.obtenerDashboard(eventoId);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/analiticas/{eventoId}")
    public ResponseEntity<DashboardResponse> obtenerAnaliticas(@PathVariable UUID eventoId) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(eventoId);
        DashboardResponse response = reportesService.obtenerDashboard(eventoId);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{eventoId}/catalogo")
    public ResponseEntity<CatalogoReportesResponseDTO> obtenerCatalogo(@PathVariable UUID eventoId) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(eventoId);
        return ResponseEntity.ok(reporteExportService.obtenerCatalogo(eventoId));
    }

    @GetMapping("/{eventoId}/vista-previa")
    public ResponseEntity<VistaPreviaReporteResponseDTO> obtenerVistaPrevia(
            @PathVariable UUID eventoId,
            @RequestParam TipoReporteEnum tipo,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) List<EstadoGeneralEnum> estadoGeneral,
            @RequestParam(required = false) List<EstadoPagoEnum> estadoPago,
            @RequestParam(required = false) Boolean sinTarifa,
            @RequestParam(required = false) TipoTransaccionEnum tipoTransaccion,
            @RequestParam(required = false) EstadoTransaccionEnum estadoTransaccion,
            @RequestParam(required = false) UUID grupoId,
            @RequestParam(required = false) Boolean sinGrupo,
            @RequestParam(required = false) UUID hotelId,
            @RequestParam(required = false) Boolean sinHabitacion,
            @RequestParam(required = false) UUID beneficioId,
            @RequestParam(required = false) MedTransporteEnum medioTransporte,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaDesde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaHasta,
            @RequestParam(required = false) List<String> columnas,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size
    ) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(eventoId);
        FiltroReporteRequest filtro = new FiltroReporteRequest(
                search,
                estadoGeneral,
                estadoPago,
                sinTarifa,
                tipoTransaccion,
                estadoTransaccion,
                grupoId,
                sinGrupo,
                hotelId,
                sinHabitacion,
                beneficioId,
                medioTransporte,
                fechaDesde,
                fechaHasta,
                columnas
        );
        return ResponseEntity.ok(reporteExportService.obtenerVistaPrevia(eventoId, tipo, filtro, page, size));
    }

    @GetMapping("/{eventoId}/exportar")
    public ResponseEntity<byte[]> exportarReporte(
            @PathVariable UUID eventoId,
            @RequestParam TipoReporteEnum tipo,
            @RequestParam FormatoReporteEnum formato,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) List<EstadoGeneralEnum> estadoGeneral,
            @RequestParam(required = false) List<EstadoPagoEnum> estadoPago,
            @RequestParam(required = false) Boolean sinTarifa,
            @RequestParam(required = false) TipoTransaccionEnum tipoTransaccion,
            @RequestParam(required = false) EstadoTransaccionEnum estadoTransaccion,
            @RequestParam(required = false) UUID grupoId,
            @RequestParam(required = false) Boolean sinGrupo,
            @RequestParam(required = false) UUID hotelId,
            @RequestParam(required = false) Boolean sinHabitacion,
            @RequestParam(required = false) UUID beneficioId,
            @RequestParam(required = false) MedTransporteEnum medioTransporte,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaDesde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaHasta,
            @RequestParam(required = false) List<String> columnas
    ) {
        tenantOwnershipGuard.assertCurrentUserOwnsEvento(eventoId);
        FiltroReporteRequest filtro = new FiltroReporteRequest(
                search,
                estadoGeneral,
                estadoPago,
                sinTarifa,
                tipoTransaccion,
                estadoTransaccion,
                grupoId,
                sinGrupo,
                hotelId,
                sinHabitacion,
                beneficioId,
                medioTransporte,
                fechaDesde,
                fechaHasta,
                columnas
        );

        ReporteExportResult result = reporteExportService.exportar(eventoId, tipo, formato, filtro);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(result.nombreArchivo(), StandardCharsets.UTF_8)
                .build();

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(result.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(result.contenido());
    }
}
