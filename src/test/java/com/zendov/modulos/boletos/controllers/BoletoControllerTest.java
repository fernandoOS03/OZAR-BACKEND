package com.zendov.modulos.boletos.controllers;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.GlobalExceptionHandler;
import com.zendov.core.exceptions.ModuleDisabledException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.modulos.boletos.services.BoletoService;
import com.zendov.shared.enums.ModuloEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class BoletoControllerTest {

    @Mock
    private BoletoService boletoService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        BoletoController controller = new BoletoController(boletoService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("A-07: POST /api/v1/boletos/enviar/{id} retorna 200 OK con BoletoEmisionResponseDTO tipado")
    void enviarBoleto_exitosoRetornaDtoTipado() throws Exception {
        UUID id = UUID.randomUUID();
        when(boletoService.enviarBoletoIndividual(id)).thenReturn("%PDF-1.4".getBytes());

        mockMvc.perform(post("/api/v1/boletos/enviar/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.participanteId").value(id.toString()))
                .andExpect(jsonPath("$.mensaje").value(org.hamcrest.Matchers.containsString("Boleto generado exitosamente")));

        verify(boletoService).enviarBoletoIndividual(id);
    }

    @Test
    @DisplayName("A-07: POST /api/v1/boletos/enviar/{id} delega excepciones de dominio a GlobalExceptionHandler")
    void enviarBoleto_delegaExcepcionesAlHandler() throws Exception {
        UUID id = UUID.randomUUID();

        doThrow(new BadRequestException("El participante no tiene estado CONFIRMADO o COMPLETADO"))
                .when(boletoService).enviarBoletoIndividual(id);
        mockMvc.perform(post("/api/v1/boletos/enviar/{id}", id))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("El participante no tiene estado CONFIRMADO o COMPLETADO"));

        doThrow(new ModuleDisabledException(ModuloEnum.BOLETOS))
                .when(boletoService).enviarBoletoIndividual(id);
        mockMvc.perform(post("/api/v1/boletos/enviar/{id}", id))
                .andExpect(status().isForbidden());

        doThrow(new ResourceNotFoundException("Participante no encontrado: " + id))
                .when(boletoService).enviarBoletoIndividual(id);
        mockMvc.perform(post("/api/v1/boletos/enviar/{id}", id))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("POST /api/v1/boletos/enviar/{id} rechaza UUID inválido con 400 Bad Request")
    void enviarBoleto_rechazaUuidInvalido() throws Exception {
        mockMvc.perform(post("/api/v1/boletos/enviar/no-es-uuid"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(boletoService);
    }

    @Test
    @DisplayName("GET /api/v1/boletos/preview/{id} retorna PDF inline")
    void previewBoleto_retornaPdfInline() throws Exception {
        UUID id = UUID.randomUUID();
        byte[] pdfBytes = "%PDF-PREVIEW".getBytes();
        when(boletoService.generarPdfParticipante(id)).thenReturn(pdfBytes);

        mockMvc.perform(get("/api/v1/boletos/preview/{id}", id))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"boleto-preview-" + id + ".pdf\""))
                .andExpect(content().bytes(pdfBytes));
    }
}
