package com.goodNews.genesis.modulos.correos.controllers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.goodNews.genesis.modulos.correos.dtos.PlantillaCorreoRequestDTO;
import com.goodNews.genesis.modulos.correos.dtos.PlantillaCorreoResponseDTO;
import com.goodNews.genesis.modulos.correos.services.PlantillaCorreoService;
import com.goodNews.genesis.shared.enums.TipoDisparadorEnum;

@ExtendWith(MockitoExtension.class)
class PlantillaCorreoControllerTest {

    @Mock
    private PlantillaCorreoService plantillaCorreoService;

    private PlantillaCorreoController controller;

    @BeforeEach
    void setUp() {
        controller = new PlantillaCorreoController(plantillaCorreoService);
    }

    @Test
    @DisplayName("listarTodas delega a plantillaCorreoService")
    void listarTodas() {
        when(plantillaCorreoService.listarTodas()).thenReturn(List.of());

        ResponseEntity<List<PlantillaCorreoResponseDTO>> response = controller.listarTodas();

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(plantillaCorreoService).listarTodas();
    }

    @Test
    @DisplayName("obtenerPorId delega a plantillaCorreoService")
    void obtenerPorId() {
        UUID id = UUID.randomUUID();
        when(plantillaCorreoService.obtenerPorId(id)).thenReturn(null);

        ResponseEntity<PlantillaCorreoResponseDTO> response = controller.obtenerPorId(id);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(plantillaCorreoService).obtenerPorId(id);
    }

    @Test
    @DisplayName("crear delega a plantillaCorreoService")
    void crear() {
        PlantillaCorreoRequestDTO dto = new PlantillaCorreoRequestDTO();
        when(plantillaCorreoService.crear(dto)).thenReturn(null);

        ResponseEntity<PlantillaCorreoResponseDTO> response = controller.crear(dto);

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        verify(plantillaCorreoService).crear(dto);
    }

    @Test
    @DisplayName("actualizar delega a plantillaCorreoService")
    void actualizar() {
        UUID id = UUID.randomUUID();
        PlantillaCorreoRequestDTO dto = new PlantillaCorreoRequestDTO();
        when(plantillaCorreoService.actualizar(id, dto)).thenReturn(null);

        ResponseEntity<PlantillaCorreoResponseDTO> response = controller.actualizar(id, dto);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(plantillaCorreoService).actualizar(id, dto);
    }

    @Test
    @DisplayName("listarDisparadores retorna todos los disparadores")
    void listarDisparadores() {
        ResponseEntity<List<String>> response = controller.listarDisparadores();

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(TipoDisparadorEnum.values().length, response.getBody().size());
    }

    @Test
    @DisplayName("preview delega a plantillaCorreoService")
    void preview() {
        UUID id = UUID.randomUUID();
        when(plantillaCorreoService.previewConEjemplo(id)).thenReturn("<h1>Preview</h1>");

        ResponseEntity<Map<String, String>> response = controller.preview(id);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("<h1>Preview</h1>", response.getBody().get("html"));
        verify(plantillaCorreoService).previewConEjemplo(id);
    }
}
