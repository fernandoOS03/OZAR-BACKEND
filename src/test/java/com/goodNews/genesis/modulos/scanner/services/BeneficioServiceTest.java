package com.goodNews.genesis.modulos.scanner.services;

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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.scanner.dtos.ActualizarBeneficioRequestDTO;
import com.goodNews.genesis.modulos.scanner.dtos.BeneficioResponseDTO;
import com.goodNews.genesis.modulos.scanner.dtos.CrearBeneficioRequestDTO;
import com.goodNews.genesis.modulos.scanner.entities.BeneficioEntity;
import com.goodNews.genesis.modulos.scanner.repositories.BeneficioRepository;

@ExtendWith(MockitoExtension.class)
class BeneficioServiceTest {

    @Mock
    private BeneficioRepository beneficioRepository;

    @Mock
    private EventoRepository eventoRepository;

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

        beneficio = new BeneficioEntity();
        beneficio.setId(UUID.randomUUID());
        beneficio.setNombre("Almuerzo");
        beneficio.setOrden(2);
        beneficio.setEstado(true);
        beneficio.setEvento(evento);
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
        when(eventoRepository.existsById(eventoId)).thenReturn(true);
        when(beneficioRepository.findActivosByEventoIdOrderByOrdenAsc(eventoId)).thenReturn(List.of(beneficio));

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
