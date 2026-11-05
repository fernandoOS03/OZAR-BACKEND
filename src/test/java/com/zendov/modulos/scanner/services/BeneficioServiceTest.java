package com.zendov.modulos.scanner.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.scanner.dtos.ActualizarBeneficioRequestDTO;
import com.zendov.modulos.scanner.dtos.BeneficioResponseDTO;
import com.zendov.modulos.scanner.dtos.CrearBeneficioRequestDTO;
import com.zendov.modulos.scanner.entities.BeneficioEntity;
import com.zendov.modulos.scanner.repositories.BeneficioRepository;

@ExtendWith(MockitoExtension.class)
class BeneficioServiceTest {

    @Mock
    private BeneficioRepository beneficioRepository;

    @Mock
    private EventoRepository eventoRepository;

    @Mock
    private TenantRunner tenantRunner;

    @InjectMocks
    private BeneficioService beneficioService;

    private UUID eventoId;
    private EventoEntity evento;
    private BeneficioEntity beneficio;

    @BeforeEach
    void setUp() {
        eventoId = UUID.randomUUID();
        evento = new EventoEntity();
        evento.setId(eventoId);
        evento.setNombre("Conferencia Tech");
        evento.setTenantId("evt_conf_tech");

        org.mockito.Mockito.lenient().when(tenantRunner.runInTenantContext(any(), any(Supplier.class)))
                .thenAnswer(inv -> {
                    Supplier<?> action = inv.getArgument(1);
                    return action.get();
                });

        beneficio = new BeneficioEntity();
        beneficio.setId(UUID.randomUUID());
        beneficio.setNombre("Almuerzo");
        beneficio.setOrden(2);
        beneficio.setEstado(true);
    }

    @Test
    @DisplayName("Debe crear un beneficio asociado al evento")
    void crearBeneficio_exitoso() {
        CrearBeneficioRequestDTO request = new CrearBeneficioRequestDTO("Almuerzo", 2);

        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(beneficioRepository.save(any(BeneficioEntity.class))).thenAnswer(inv -> {
            BeneficioEntity b = inv.getArgument(0);
            b.setId(UUID.randomUUID());
            return b;
        });

        BeneficioResponseDTO response = beneficioService.crearBeneficio(eventoId, request);

        assertNotNull(response);
        assertEquals("Almuerzo", response.nombre());
        assertEquals(2, response.orden());
        assertTrue(response.estado());
        assertEquals(eventoId, response.eventoId());
    }

    @Test
    @DisplayName("Debe listar únicamente beneficios activos del evento")
    void listarActivosPorEvento_exitoso() {
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(beneficioRepository.findByEstadoTrueOrderByOrdenAsc()).thenReturn(List.of(beneficio));

        List<BeneficioResponseDTO> activos = beneficioService.listarActivosPorEvento(eventoId);

        assertNotNull(activos);
        assertEquals(1, activos.size());
        assertEquals("Almuerzo", activos.get(0).nombre());
    }

    @Test
    @DisplayName("Debe actualizar un beneficio existente")
    void actualizarBeneficio_exitoso() {
        ActualizarBeneficioRequestDTO request = new ActualizarBeneficioRequestDTO("Almuerzo Ejecutivo", 3, true);

        when(beneficioRepository.findById(beneficio.getId())).thenReturn(Optional.of(beneficio));
        when(beneficioRepository.save(any(BeneficioEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        BeneficioResponseDTO response = beneficioService.actualizarBeneficio(beneficio.getId(), request);

        assertNotNull(response);
        assertEquals("Almuerzo Ejecutivo", response.nombre());
        assertEquals(3, response.orden());
    }

    @Test
    @DisplayName("Debe desactivar (soft delete) un beneficio")
    void desactivarBeneficio_exitoso() {
        when(beneficioRepository.findById(beneficio.getId())).thenReturn(Optional.of(beneficio));

        beneficioService.desactivarBeneficio(beneficio.getId());

        assertFalse(beneficio.getEstado());
        verify(beneficioRepository).save(beneficio);
    }
}
