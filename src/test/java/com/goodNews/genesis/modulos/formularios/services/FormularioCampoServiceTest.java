package com.goodNews.genesis.modulos.formularios.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.goodNews.genesis.core.exceptions.BadRequestException;
import com.goodNews.genesis.core.multitenancy.TenantContext;
import com.goodNews.genesis.modulos.formularios.dtos.FormularioCampoRequestDTO;
import com.goodNews.genesis.modulos.formularios.dtos.FormularioCampoResponseDTO;
import com.goodNews.genesis.modulos.formularios.entities.FormularioCampoEntity;
import com.goodNews.genesis.modulos.formularios.enums.TipoCampoEnum;
import com.goodNews.genesis.modulos.formularios.repositories.FormularioCampoRepository;
import com.goodNews.genesis.modulos.formularios.repositories.PlantillaCampoRepository;

@ExtendWith(MockitoExtension.class)
class FormularioCampoServiceTest {

    @Mock
    private FormularioCampoRepository repository;

    @Mock
    private PlantillaCampoRepository plantillaRepository;

    @InjectMocks
    private FormularioCampoService service;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private FormularioCampoRequestDTO dto(TipoCampoEnum tipo, List<String> opciones, String reglasJson) {
        try {
            return new FormularioCampoRequestDTO(
                    "campo_test",
                    "Campo de prueba",
                    tipo,
                    true,
                    opciones,
                    1,
                    reglasJson == null ? null : objectMapper.readTree(reglasJson));
        } catch (JsonProcessingException e) {
            throw new RuntimeException(e);
        }
    }

    @BeforeEach
    void setUp() {
        TenantContext.setCurrentTenant("test_tenant");
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void selectConOpcionesSeCreaNormalmente() {
        when(repository.existsByLlave(any())).thenReturn(false);
        when(repository.save(any(FormularioCampoEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        FormularioCampoResponseDTO res = service.crearCampo(dto(TipoCampoEnum.SELECT, List.of("A", "B"), null));
        assertEquals("campo_test", res.llave());
    }

    @Test
    void selectSinOpcionesNiDataSourceRechazado() {
        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> service.crearCampo(dto(TipoCampoEnum.SELECT, null, null)));
        assertTrue(ex.getMessage().contains("SELECT"));
    }

    @Test
    void selectConDataSourceNoExigeOpcionesManuales() {
        when(repository.existsByLlave(any())).thenReturn(false);
        when(repository.save(any(FormularioCampoEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        FormularioCampoResponseDTO res = service.crearCampo(
                dto(TipoCampoEnum.SELECT, List.of(), "{\"dataSource\": \"COUNTRIES\"}"));
        assertEquals("campo_test", res.llave());
    }

    @Test
    void dataSourceDesconocidoRechazado() {
        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> service.crearCampo(dto(TipoCampoEnum.SELECT, null, "{\"dataSource\": \"ALIENS\"}")));
        assertTrue(ex.getMessage().contains("ALIENS"));
    }

    @Test
    void documentoYFileNoExigenOpciones() {
        when(repository.existsByLlave(any())).thenReturn(false);
        when(repository.save(any(FormularioCampoEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        assertTrue(service.crearCampo(dto(TipoCampoEnum.DOCUMENTO, null, null)) != null);
        assertTrue(service.crearCampo(dto(TipoCampoEnum.FILE, null, null)) != null);
    }

    @Test
    void reordenarAsignaOrdenSegunLista() {
        UUID idA = UUID.randomUUID();
        UUID idB = UUID.randomUUID();
        FormularioCampoEntity campoA = new FormularioCampoEntity();
        campoA.setId(idA);
        FormularioCampoEntity campoB = new FormularioCampoEntity();
        campoB.setId(idB);

        when(repository.findById(idA)).thenReturn(Optional.of(campoA));
        when(repository.findById(idB)).thenReturn(Optional.of(campoB));

        service.reordenarCampos(List.of(idA, idB));

        assertEquals(1, campoA.getOrden());
        assertEquals(2, campoB.getOrden());
    }
}
