package com.zendov.modulos.pagos.controllers;

import com.zendov.core.config.ApiRoutes;
import com.zendov.core.security.CustomUserDetails;
import com.zendov.modulos.pagos.dtos.AbonoRequestDTO;
import com.zendov.modulos.pagos.dtos.AbonoResponseDTO;
import com.zendov.modulos.pagos.dtos.AnularAbonoRequestDTO;
import com.zendov.modulos.pagos.dtos.CuentaCobroResumenDTO;
import com.zendov.modulos.pagos.dtos.KpiCuentaCobroDTO;
import com.zendov.modulos.pagos.dtos.PaginaMovimientosArqueoDTO;
import com.zendov.modulos.pagos.dtos.TransaccionDTO;
import com.zendov.modulos.pagos.enums.EstadoTransaccionEnum;
import com.zendov.modulos.pagos.enums.MacroTipoCanalArqueoEnum;
import com.zendov.modulos.pagos.services.PayService;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.shared.enums.EstadoPagoEnum;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.zendov.core.security.annotations.RequiresModule;
import com.zendov.shared.enums.ModuloEnum;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/pagos")
@RequiredArgsConstructor
@RequiresModule(ModuloEnum.PAGOS)
public class AccountPayController {

    private final PayService payService;
    private final TenantOwnershipGuard tenantOwnershipGuard;

    @PostMapping
    public ResponseEntity<AbonoResponseDTO> agregarAbono(@RequestBody @Valid AbonoRequestDTO dto) {
        assertOwnership();
        AbonoResponseDTO abono = payService.registrarNuevoAbono(dto);
        return ResponseEntity.status(HttpStatus.OK).body(abono);
    }

    @GetMapping("/cuentas")
    public ResponseEntity<Page<CuentaCobroResumenDTO>> listarCuentas(
            @RequestParam(required = false) EstadoPagoEnum estadoPago,
            @RequestParam(required = false) Boolean sinTarifa,
            @RequestParam(required = false) String search,
            @PageableDefault(size = 20) Pageable pageable) {
        assertOwnership();
        if (pageable.getPageSize() > 100) {
            throw new com.zendov.core.exceptions.BadRequestException("El tamaño máximo de página es 100");
        }
        Pageable effectivePageable = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
        return ResponseEntity.ok(payService.listarCuentas(estadoPago, sinTarifa, search, effectivePageable));
    }

    @GetMapping("/cuentas/kpis")
    public ResponseEntity<List<KpiCuentaCobroDTO>> obtenerKpis() {
        assertOwnership();
        return ResponseEntity.ok(payService.obtenerKpisGlobales());
    }

    @GetMapping("/cuentas/{cuentaPagoId}/transacciones")
    public ResponseEntity<java.util.List<TransaccionDTO>> listarTransacciones(
            @PathVariable java.util.UUID cuentaPagoId) {
        assertOwnership();
        return ResponseEntity.ok(payService.listarTransacciones(cuentaPagoId));
    }

    @PostMapping("/cuentas/{cuentaPagoId}/abonos")
    public ResponseEntity<AbonoResponseDTO> registrarAbono(
            @PathVariable java.util.UUID cuentaPagoId,
            @RequestBody @Valid AbonoRequestDTO dto) {
        assertOwnership();
        if (!cuentaPagoId.equals(dto.cuentaId())) {
            throw new com.zendov.core.exceptions.BadRequestException("El ID de cuenta no coincide con la solicitud");
        }
        return ResponseEntity.ok(payService.registrarNuevoAbono(dto));
    }

    @PostMapping("/transacciones/{id}/anular")
    public ResponseEntity<TransaccionDTO> anularAbono(
            @PathVariable UUID id,
            @Valid @RequestBody AnularAbonoRequestDTO dto,
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        assertOwnership();
        UUID operadorId = userDetails != null ? userDetails.getUserId() : null;
        TransaccionDTO transaccion = payService.anularAbono(id, dto, operadorId);
        return ResponseEntity.ok(transaccion);
    }

    @GetMapping("/movimientos")
    public ResponseEntity<PaginaMovimientosArqueoDTO> obtenerMovimientos(
            @RequestParam(required = false) UUID canalPagoId,
            @RequestParam(required = false) MacroTipoCanalArqueoEnum tipoCanal,
            @RequestParam(required = false) EstadoTransaccionEnum estado,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaDesde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaHasta,
            @RequestParam(required = false) String search,
            @PageableDefault(size = 20) Pageable pageable) {
        assertOwnership();
        if (pageable.getPageSize() > 100) {
            throw new com.zendov.core.exceptions.BadRequestException("El tamaño máximo de página es 100");
        }
        return ResponseEntity.ok(payService.obtenerMovimientosArqueo(canalPagoId, tipoCanal, estado, fechaDesde, fechaHasta, search, pageable));
    }

    @GetMapping("/cuentas/exportar")
    public ResponseEntity<byte[]> exportarCuentas(
            @RequestParam(required = false) EstadoPagoEnum estadoPago,
            @RequestParam(required = false) Boolean sinTarifa,
            @RequestParam(required = false) String search) {
        assertOwnership();
        byte[] csv = payService.exportarCuentasCSV(estadoPago, sinTarifa, search);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, "text/csv; charset=UTF-8")
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=cuentas-cobro.csv")
                .body(csv);
    }

    @GetMapping("/movimientos/exportar")
    public ResponseEntity<byte[]> exportarMovimientos(
            @RequestParam(required = false) UUID canalPagoId,
            @RequestParam(required = false) MacroTipoCanalArqueoEnum tipoCanal,
            @RequestParam(required = false) EstadoTransaccionEnum estado,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaDesde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaHasta,
            @RequestParam(required = false) String search) {
        assertOwnership();
        byte[] csv = payService.exportarMovimientosCSV(canalPagoId, tipoCanal, estado, fechaDesde, fechaHasta, search);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, "text/csv; charset=UTF-8")
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=arqueo-caja.csv")
                .body(csv);
    }

    private void assertOwnership() {
        tenantOwnershipGuard.assertCurrentUserOwnsTenant(TenantContext.getCurrentTenant());
    }
}
