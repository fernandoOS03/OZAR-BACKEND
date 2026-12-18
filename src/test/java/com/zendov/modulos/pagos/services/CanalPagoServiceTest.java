package com.zendov.modulos.pagos.services;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.modulos.pagos.dtos.CanalPagoDTO;
import com.zendov.modulos.pagos.dtos.CanalPagoRequestDTO;
import com.zendov.modulos.pagos.entities.CanalPagoEntity;
import com.zendov.modulos.pagos.enums.TipoMetodoPago;
import com.zendov.modulos.pagos.repositories.CanalPagoRepository;
import com.zendov.shared.services.CatalogoService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ParameterizedPreparedStatementSetter;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CanalPagoServiceTest {

    @Mock
    private CanalPagoRepository repository;

    @InjectMocks
    private CanalPagoService service;

    @Test
    @DisplayName("Debe listar todos los canales activos")
    void debeListarTodosLosCanales() {
        UUID id = UUID.randomUUID();
        CanalPagoEntity entidad = CanalPagoEntity.builder()
                .id(id)
                .tipo(TipoMetodoPago.TRANSFERENCIA_BANCARIA)
                .nombre("BCP")
                .activo(true)
                .esDefault(false)
                .updatedAt(LocalDateTime.now())
                .build();

        when(repository.findAllActivos()).thenReturn(List.of(entidad));

        List<CanalPagoDTO> resultado = service.listarTodos();

        assertThat(resultado).hasSize(1);
        assertThat(resultado.getFirst().id()).isEqualTo(id);
        assertThat(resultado.getFirst().nombre()).isEqualTo("BCP");
    }

    @Test
    @DisplayName("Debe crear un canal de pago con solo tipo, nombre y activo")
    void debeCrearCanalCorrectamente() {
        CanalPagoRequestDTO request = new CanalPagoRequestDTO(TipoMetodoPago.BILLETERA_DIGITAL, "Yape", true);
        UUID id = UUID.randomUUID();

        when(repository.existsByTipoAndNombreIgnoreCaseAndDeletedAtIsNull(request.tipo(), request.nombre()))
                .thenReturn(false);

        when(repository.save(any(CanalPagoEntity.class))).thenAnswer(invocation -> {
            CanalPagoEntity guardado = invocation.getArgument(0);
            guardado.setId(id);
            guardado.setUpdatedAt(LocalDateTime.now());
            return guardado;
        });

        CanalPagoDTO creado = service.crear(request);

        assertThat(creado.id()).isEqualTo(id);
        assertThat(creado.nombre()).isEqualTo("Yape");
        assertThat(creado.tipo()).isEqualTo(TipoMetodoPago.BILLETERA_DIGITAL);
        assertThat(creado.activo()).isTrue();
    }

    @Test
    @DisplayName("Debe lanzar excepción si el canal ya existe")
    void debeFallarSiCanalYaExiste() {
        CanalPagoRequestDTO request = new CanalPagoRequestDTO(TipoMetodoPago.EFECTIVO, "Efectivo", true);

        when(repository.existsByTipoAndNombreIgnoreCaseAndDeletedAtIsNull(request.tipo(), request.nombre()))
                .thenReturn(true);

        assertThatThrownBy(() -> service.crear(request))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Ya existe un canal 'Efectivo'");
    }

    @Test
    @DisplayName("Debe actualizar un canal de pago")
    void debeActualizarCanal() {
        UUID id = UUID.randomUUID();
        CanalPagoEntity existente = CanalPagoEntity.builder()
                .id(id)
                .tipo(TipoMetodoPago.BILLETERA_DIGITAL)
                .nombre("Plin")
                .activo(true)
                .build();

        when(repository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(existente));
        when(repository.existsByTipoAndNombreIgnoreCaseAndIdNotAndDeletedAtIsNull(any(), any(), eq(id)))
                .thenReturn(false);
        when(repository.save(any(CanalPagoEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        CanalPagoRequestDTO request = new CanalPagoRequestDTO(TipoMetodoPago.BILLETERA_DIGITAL, "Plin Actualizado", false);
        CanalPagoDTO actualizado = service.actualizar(id, request);

        assertThat(actualizado.nombre()).isEqualTo("Plin Actualizado");
        assertThat(actualizado.activo()).isFalse();
    }

    @Test
    @DisplayName("Debe sembrar canales desde CatalogoService + Efectivo en batch solo para tenant válido")
    @SuppressWarnings("unchecked")
    void debeSembrarCanalesInicialesEnEsquema() {
        CatalogoService catalogoService = mock(CatalogoService.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        when(catalogoService.obtenerEntidadesFinancieras()).thenReturn(
                new CatalogoService.EntidadesFinancieras(List.of("Yape"), List.of("BCP"), List.of("Caja Arequipa")));

        CanalPagoService batchService = new CanalPagoService(repository, catalogoService, jdbcTemplate);
        batchService.sembrarCanalesInicialesEnEsquema("evt_pagos_test");

        verify(jdbcTemplate).batchUpdate(
                argThat((String sql) -> sql.contains("\"evt_pagos_test\".canal_pago") && sql.contains("ON CONFLICT")),
                argThat((List<?> list) -> list.size() == 4),
                eq(4),
                any(ParameterizedPreparedStatementSetter.class));

        assertThatThrownBy(() -> batchService.sembrarCanalesInicialesEnEsquema("public"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
