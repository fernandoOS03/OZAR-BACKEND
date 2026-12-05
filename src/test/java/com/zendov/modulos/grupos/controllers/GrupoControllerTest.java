package com.zendov.modulos.grupos.controllers;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.exceptions.GlobalExceptionHandler;
import com.zendov.modulos.grupos.dtos.GrupoRequestDTO;
import com.zendov.modulos.grupos.dtos.GrupoResponseDTO;
import com.zendov.modulos.grupos.services.GrupoService;

@ExtendWith(MockitoExtension.class)
class GrupoControllerTest {

    private MockMvc mockMvc;

    @Mock
    private GrupoService grupoService;

    @InjectMocks
    private GrupoController controller;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("GET /api/v1/grupos - Debe listar los grupos correctamente")
    void debeListarGrupos() throws Exception {
        UUID id = UUID.randomUUID();
        GrupoResponseDTO dto = new GrupoResponseDTO(
                id,
                "Grupo Alpha",
                "MASCULINO",
                15,
                25,
                5,
                Map.of(),
                3,
                null,
                null,
                null
        );

        when(grupoService.listarGrupos()).thenReturn(List.of(dto));

        mockMvc.perform(get("/api/v1/grupos")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id", is(id.toString())))
                .andExpect(jsonPath("$[0].nombre", is("Grupo Alpha")))
                .andExpect(jsonPath("$[0].genero", is("MASCULINO")))
                .andExpect(jsonPath("$[0].alumnosActuales", is(3)));
    }

    @Test
    @DisplayName("POST /api/v1/grupos - Debe crear un grupo y retornar 201 Created")
    void debeCrearGrupo() throws Exception {
        UUID id = UUID.randomUUID();
        GrupoRequestDTO request = new GrupoRequestDTO(
                "Grupo Beta",
                "MIXTO",
                10,
                20,
                6,
                null,
                Map.of()
        );

        GrupoResponseDTO response = new GrupoResponseDTO(
                id,
                "Grupo Beta",
                "MIXTO",
                10,
                20,
                6,
                Map.of(),
                0,
                null,
                null,
                null
        );

        when(grupoService.crearGrupo(any(GrupoRequestDTO.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/grupos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id", is(id.toString())))
                .andExpect(jsonPath("$.nombre", is("Grupo Beta")))
                .andExpect(jsonPath("$.genero", is("MIXTO")))
                .andExpect(jsonPath("$.capacidadMax", is(6)));
    }

    @Test
    @DisplayName("PATCH /api/v1/grupos/participantes/{participanteId}/reasignar - Debe reasignar participante")
    void debeReasignarParticipante() throws Exception {
        UUID participanteId = UUID.randomUUID();
        UUID nuevoGrupoId = UUID.randomUUID();

        GrupoResponseDTO response = new GrupoResponseDTO(
                nuevoGrupoId,
                "Grupo Destino",
                "MASCULINO",
                12,
                25,
                5,
                Map.of(),
                2,
                null,
                null,
                null
        );

        when(grupoService.reasignarParticipante(eq(participanteId), eq(nuevoGrupoId))).thenReturn(response);

        mockMvc.perform(patch("/api/v1/grupos/participantes/{participanteId}/reasignar", participanteId)
                        .param("nuevoGrupoId", nuevoGrupoId.toString())
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(nuevoGrupoId.toString())))
                .andExpect(jsonPath("$.nombre", is("Grupo Destino")))
                .andExpect(jsonPath("$.alumnosActuales", is(2)));
    }

    @Test
    @DisplayName("POST /api/v1/grupos - Debe rechazar capacidadMax menor a 1 con 400")
    void crearGrupo_rechazaCapacidadMenorAUno() throws Exception {
        GrupoRequestDTO request = new GrupoRequestDTO(
                "Grupo Inválido",
                "MIXTO",
                0,
                99,
                0,
                null,
                Map.of()
        );

        mockMvc.perform(post("/api/v1/grupos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)))
                .andExpect(jsonPath("$.code", is("VALIDATION_ERROR")));

        verifyNoInteractions(grupoService);
    }

    @Test
    @DisplayName("POST /api/v1/grupos - Debe rechazar edadMinima negativa con 400")
    void crearGrupo_rechazaEdadMinimaNegativa() throws Exception {
        GrupoRequestDTO request = new GrupoRequestDTO(
                "Grupo Inválido",
                "MIXTO",
                -1,
                20,
                5,
                null,
                Map.of()
        );

        mockMvc.perform(post("/api/v1/grupos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)))
                .andExpect(jsonPath("$.code", is("VALIDATION_ERROR")));

        verifyNoInteractions(grupoService);
    }

    @Test
    @DisplayName("PUT /api/v1/grupos/{id} - Debe rechazar edadMaxima negativa con 400")
    void editarGrupo_rechazaEdadMaximaNegativa() throws Exception {
        UUID grupoId = UUID.randomUUID();
        GrupoRequestDTO request = new GrupoRequestDTO(
                "Grupo Inválido",
                "MIXTO",
                0,
                -1,
                5,
                null,
                Map.of()
        );

        mockMvc.perform(put("/api/v1/grupos/{id}", grupoId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)))
                .andExpect(jsonPath("$.code", is("VALIDATION_ERROR")));

        verifyNoInteractions(grupoService);
    }

    @Test
    @DisplayName("POST /api/v1/grupos - Debe aceptar valores límite válidos (capacidadMax=1, edadMinima=0, edadMaxima=0)")
    void crearGrupo_aceptaValoresLimiteValidos() throws Exception {
        UUID id = UUID.randomUUID();
        GrupoRequestDTO request = new GrupoRequestDTO(
                "Grupo Límite",
                "MIXTO",
                0,
                0,
                1,
                null,
                Map.of()
        );
        GrupoResponseDTO response = new GrupoResponseDTO(
                id,
                "Grupo Límite",
                "MIXTO",
                0,
                0,
                1,
                Map.of(),
                0,
                null,
                null,
                null
        );
        when(grupoService.crearGrupo(any(GrupoRequestDTO.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/grupos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.capacidadMax", is(1)));

        verify(grupoService).crearGrupo(any(GrupoRequestDTO.class));
    }
}
