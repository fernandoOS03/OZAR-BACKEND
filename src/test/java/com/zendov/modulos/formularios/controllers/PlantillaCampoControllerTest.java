package com.zendov.modulos.formularios.controllers;

import com.zendov.core.exceptions.GlobalExceptionHandler;
import com.zendov.modulos.formularios.dtos.PlantillaCampoDTO;
import com.zendov.modulos.formularios.enums.PlantillaModuloEnum;
import com.zendov.modulos.formularios.enums.TipoCampoEnum;
import com.zendov.modulos.formularios.services.PlantillaCampoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class PlantillaCampoControllerTest {

    @Mock
    private PlantillaCampoService plantillaCampoService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        PlantillaCampoController controller = new PlantillaCampoController(plantillaCampoService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("A-05: PlantillaCampoController tipa modulo con PlantillaModuloEnum y contempla todos los módulos de plantilla")
    void verificaContratoTipadoPlantillaModuloEnum() throws NoSuchMethodException {
        assertEquals(PlantillaModuloEnum.class,
                PlantillaCampoController.class.getMethod("obtenerTodas", PlantillaModuloEnum.class)
                        .getParameterTypes()[0]);
        assertEquals(10, PlantillaModuloEnum.values().length);
    }

    @Test
    @DisplayName("A-05: GET /api/v1/plantillas-campo acepta sin parámetro, GENERAL, VIAJES y rechaza módulo inválido con 400")
    void obtenerTodas_filtraPorEnumYRechazaInvalido() throws Exception {
        PlantillaCampoDTO dtoGeneral = PlantillaCampoDTO.builder()
                .id(UUID.randomUUID())
                .llave("pais")
                .etiqueta("País")
                .tipo(TipoCampoEnum.SELECT)
                .modulo("GENERAL")
                .orden(1)
                .build();
        PlantillaCampoDTO dtoViajes = PlantillaCampoDTO.builder()
                .id(UUID.randomUUID())
                .llave("nro_vuelo")
                .etiqueta("Número de vuelo")
                .tipo(TipoCampoEnum.TEXT)
                .modulo("VIAJES")
                .orden(1)
                .build();

        when(plantillaCampoService.obtenerPorModulo(null)).thenReturn(List.of(dtoGeneral, dtoViajes));
        when(plantillaCampoService.obtenerPorModulo(PlantillaModuloEnum.GENERAL)).thenReturn(List.of(dtoGeneral));
        when(plantillaCampoService.obtenerPorModulo(PlantillaModuloEnum.VIAJES)).thenReturn(List.of(dtoViajes));

        mockMvc.perform(get("/api/v1/plantillas-campo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        mockMvc.perform(get("/api/v1/plantillas-campo").param("modulo", "GENERAL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].llave").value("pais"));

        mockMvc.perform(get("/api/v1/plantillas-campo").param("modulo", "VIAJES"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].llave").value("nro_vuelo"));

        verify(plantillaCampoService).obtenerPorModulo(null);
        verify(plantillaCampoService).obtenerPorModulo(PlantillaModuloEnum.GENERAL);
        verify(plantillaCampoService).obtenerPorModulo(PlantillaModuloEnum.VIAJES);

        mockMvc.perform(get("/api/v1/plantillas-campo").param("modulo", "INVALID"))
                .andExpect(status().isBadRequest());

        verifyNoMoreInteractions(plantillaCampoService);
    }
}
