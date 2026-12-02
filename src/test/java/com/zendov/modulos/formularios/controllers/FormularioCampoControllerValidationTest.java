package com.zendov.modulos.formularios.controllers;

import com.zendov.core.exceptions.GlobalExceptionHandler;
import com.zendov.modulos.formularios.dtos.FormularioCampoResponseDTO;
import com.zendov.modulos.formularios.services.FormularioCampoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.annotation.Validated;
import org.springframework.validation.beanvalidation.MethodValidationInterceptor;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class FormularioCampoControllerValidationTest {

    @Mock
    private FormularioCampoService formularioCampoService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        FormularioCampoController target = new FormularioCampoController(formularioCampoService);
        ProxyFactory factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new MethodValidationInterceptor());
        FormularioCampoController proxy = (FormularioCampoController) factory.getProxy();

        mockMvc = MockMvcBuilders.standaloneSetup(proxy)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("A-05: FormularioCampoController debe estar anotado con @Validated")
    void controladorTieneAnotacionValidated() {
        assertTrue(FormularioCampoController.class.isAnnotationPresent(Validated.class));
    }

    @Test
    @DisplayName("A-05: POST /bulk, PUT /bulk y PUT / rechazan lista vacía con 400 Bad Request")
    void bulkEndpoints_rechazanListaVacia() throws Exception {
        mockMvc.perform(post("/api/v1/formularios/campos/bulk")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[]"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/v1/formularios/campos/bulk")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[]"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/v1/formularios/campos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[]"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(formularioCampoService);
    }

    @Test
    @DisplayName("A-05: POST /bulk, PUT /bulk y PUT / rechazan elemento inválido en List<@Valid FormularioCampoBulkItemDTO> con 400")
    void bulkEndpoints_rechazanElementoInvalido() throws Exception {
        String invalidItemPayload = """
                [
                  {
                    "llave": "llave invalida!",
                    "etiqueta": "",
                    "tipo": "TEXT",
                    "requerido": true
                  }
                ]
                """;

        mockMvc.perform(post("/api/v1/formularios/campos/bulk")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidItemPayload))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/v1/formularios/campos/bulk")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidItemPayload))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/v1/formularios/campos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidItemPayload))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(formularioCampoService);
    }

    @Test
    @DisplayName("A-05: POST /bulk acepta lista válida de FormularioCampoBulkItemDTO")
    void bulkEndpoints_aceptanListaValida() throws Exception {
        String validPayload = """
                [
                  {
                    "id": "q_1791055203628_1",
                    "llave": "universidad",
                    "etiqueta": "Universidad",
                    "tipo": "TEXT",
                    "requerido": true
                  }
                ]
                """;
        when(formularioCampoService.actualizarCamposEnLote(anyList()))
                .thenReturn(List.of(new FormularioCampoResponseDTO(
                        UUID.randomUUID(), "universidad", "Universidad", "TEXT", true, null, 1, false, null)));

        mockMvc.perform(post("/api/v1/formularios/campos/bulk")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validPayload))
                .andExpect(status().isCreated());

        verify(formularioCampoService).actualizarCamposEnLote(anyList());
    }

    @Test
    @DisplayName("A-05: GET/PUT/DELETE /{id} aceptan IDs temporales (q_*) y llaves válidas, y rechazan caracteres inválidos o >64 chars")
    void idPathVariable_validaFormatoSeguroManteniendoIdsTemporalesYLlaves() throws Exception {
        FormularioCampoResponseDTO resp = new FormularioCampoResponseDTO(
                UUID.randomUUID(), "genero", "Género", "TEXT", true, null, 1, false, null);
        when(formularioCampoService.obtenerCampoPorId("q_1791055203628_1")).thenReturn(resp);
        when(formularioCampoService.obtenerCampoPorId("genero")).thenReturn(resp);
        when(formularioCampoService.actualizarCampo(eq("q_1791055203628_1"), any())).thenReturn(resp);

        mockMvc.perform(get("/api/v1/formularios/campos/{id}", "q_1791055203628_1"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/formularios/campos/{id}", "genero"))
                .andExpect(status().isOk());

        String validBody = """
                {
                  "llave": "genero",
                  "etiqueta": "Género",
                  "tipo": "TEXT",
                  "requerido": true,
                  "orden": 1
                }
                """;
        mockMvc.perform(put("/api/v1/formularios/campos/{id}", "q_1791055203628_1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/v1/formularios/campos/{id}", "q_1791055203628_1"))
                .andExpect(status().isNoContent());

        verify(formularioCampoService).obtenerCampoPorId("q_1791055203628_1");
        verify(formularioCampoService).obtenerCampoPorId("genero");
        verify(formularioCampoService).actualizarCampo(eq("q_1791055203628_1"), any());
        verify(formularioCampoService).eliminarCampo("q_1791055203628_1");

        mockMvc.perform(get("/api/v1/formularios/campos/{id}", "bad!id"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/v1/formularios/campos/{id}", "a".repeat(65))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isBadRequest());

        mockMvc.perform(delete("/api/v1/formularios/campos/{id}", "invalid$id"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/formularios/campos/{id}", "con espacio"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/formularios/campos/{id}", "con.punto"))
                .andExpect(status().isBadRequest());

        String exact64 = "a".repeat(64);
        when(formularioCampoService.obtenerCampoPorId(exact64)).thenReturn(resp);
        mockMvc.perform(get("/api/v1/formularios/campos/{id}", exact64))
                .andExpect(status().isOk());
        verify(formularioCampoService).obtenerCampoPorId(exact64);

        // PUT /bulk donde el 1er elemento es válido y el 2do es inválido -> debe rechazar todo el lote con 400
        String mixedBulkPayload = """
                [
                  {
                    "llave": "campo_ok",
                    "etiqueta": "Campo Ok",
                    "tipo": "TEXT",
                    "requerido": true
                  },
                  {
                    "llave": "bad key",
                    "etiqueta": "",
                    "tipo": "TEXT",
                    "requerido": true
                  }
                ]
                """;
        mockMvc.perform(put("/api/v1/formularios/campos/bulk")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mixedBulkPayload))
                .andExpect(status().isBadRequest());

        verifyNoMoreInteractions(formularioCampoService);
    }
}
