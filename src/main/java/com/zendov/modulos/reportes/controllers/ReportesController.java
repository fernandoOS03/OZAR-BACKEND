package com.zendov.modulos.reportes.controllers;

import com.zendov.modulos.reportes.dtos.DashboardResponse;
import com.zendov.core.config.ApiRoutes;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.reportes.services.ReportesService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping(ApiRoutes.API_V1 + "/reportes")
@RequiredArgsConstructor
public class ReportesController {

    private final ReportesService reportesService;
    private final TenantOwnershipGuard tenantOwnershipGuard;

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
}
