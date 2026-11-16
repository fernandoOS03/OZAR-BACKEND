package com.zendov.core.multitenancy;

import com.zendov.modulos.eventos.services.EventoService;
import com.zendov.modulos.notificaciones.services.NotificacionDispatcherService;
import com.zendov.modulos.reportes.services.ReportesService;
import com.zendov.modulos.scanner.dtos.CrearBeneficioRequestDTO;
import com.zendov.modulos.scanner.services.BeneficioService;
import com.zendov.modulos.scanner.services.HistorialEscaneoService;
import com.zendov.modulos.scanner.services.StaffService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;

class NoNestedTransactionArchitectureTest {

    @Test
    @DisplayName("C-05 Arquitectura: ReportesService no debe tener @Transactional a nivel de clase ni en metodos orquestadores")
    void reportesService_noDebeTenerAnotacionTransactional() throws NoSuchMethodException {
        assertFalse(ReportesService.class.isAnnotationPresent(Transactional.class),
                "ReportesService no debe tener @Transactional a nivel de clase (evita retener conexion en 'public')");

        Method obtenerDashboard = ReportesService.class.getMethod("obtenerDashboard", UUID.class);
        assertFalse(obtenerDashboard.isAnnotationPresent(Transactional.class),
                "obtenerDashboard no debe ser @Transactional: retendria conexion en 'public' antes de llamar a TenantRunner");

        Method obtenerResumen = ReportesService.class.getMethod("obtenerResumen", UUID.class);
        assertFalse(obtenerResumen.isAnnotationPresent(Transactional.class),
                "obtenerResumen no debe ser @Transactional: retendria conexion en 'public' antes de llamar a TenantRunner");
    }

    @Test
    @DisplayName("C-05 Arquitectura: EventoService.obtenerFormularioPublico no debe ser @Transactional")
    void eventoService_obtenerFormularioPublico_noDebeSerTransactional() throws NoSuchMethodException {
        Method obtenerFormularioPublico = EventoService.class.getMethod("obtenerFormularioPublico", String.class);
        assertFalse(obtenerFormularioPublico.isAnnotationPresent(Transactional.class),
                "obtenerFormularioPublico (endpoint publico) no debe ser @Transactional: evita vector DoS por pool exhaustion");
    }

    @Test
    @DisplayName("C-05 Arquitectura: NotificacionDispatcherService no debe tener @Transactional a nivel de clase")
    void notificacionDispatcherService_noDebeTenerTransactionalAClase() {
        assertFalse(NotificacionDispatcherService.class.isAnnotationPresent(Transactional.class),
                "NotificacionDispatcherService no debe tener @Transactional a nivel de clase");
    }

    @Test
    @DisplayName("C-05 Arquitectura: BeneficioService no debe tener @Transactional en metodos que delegan a TenantRunner")
    void beneficioService_metodosConTenantRunner_noDebenSerTransactional() throws NoSuchMethodException {
        Method crearBeneficio = BeneficioService.class.getMethod("crearBeneficio", UUID.class, CrearBeneficioRequestDTO.class);
        assertFalse(crearBeneficio.isAnnotationPresent(Transactional.class),
                "crearBeneficio no debe tener @Transactional (delega a TenantRunner)");

        Method listarPorEvento = BeneficioService.class.getMethod("listarPorEvento", UUID.class);
        assertFalse(listarPorEvento.isAnnotationPresent(Transactional.class),
                "listarPorEvento no debe tener @Transactional (delega a TenantRunner)");

    }

    @Test
    @DisplayName("C-05 Arquitectura: historial y staff no deben abrir transacciones antes de TenantRunner")
    void historialYStaff_noDebenSerTransactional() throws NoSuchMethodException {
        assertFalse(HistorialEscaneoService.class.isAnnotationPresent(Transactional.class));
        assertFalse(HistorialEscaneoService.class
                .getMethod("obtenerHistorialEventosPaginado", UUID.class,
                        String.class,
                        org.springframework.data.domain.Pageable.class)
                .isAnnotationPresent(Transactional.class));
        assertFalse(HistorialEscaneoService.class
                .getMethod("obtenerHistorialEventos", UUID.class)
                .isAnnotationPresent(Transactional.class));
        assertFalse(StaffService.class
                .getMethod("listarStaffPorEvento", UUID.class)
                .isAnnotationPresent(Transactional.class));
    }
}
