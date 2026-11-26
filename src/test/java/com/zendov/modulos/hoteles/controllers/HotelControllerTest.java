package com.zendov.modulos.hoteles.controllers;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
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
import com.zendov.modulos.hoteles.dtos.HotelRequestDTO;
import com.zendov.modulos.hoteles.dtos.HotelResponseDTO;
import com.zendov.modulos.hoteles.services.HospedajeService;
import com.zendov.modulos.hoteles.services.HotelService;

@ExtendWith(MockitoExtension.class)
class HotelControllerTest {

    private MockMvc mockMvc;

    @Mock
    private HotelService hotelService;

    @Mock
    private HospedajeService hospedajeService;

    @InjectMocks
    private HotelController controller;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    @DisplayName("GET /api/v1/hoteles - Debe listar todos los hoteles")
    void debeListarHoteles() throws Exception {
        UUID hotelId = UUID.randomUUID();
        HotelResponseDTO dto = new HotelResponseDTO(
                hotelId,
                "Hotel Sol",
                "Av. El Sol 123",
                List.of()
        );

        when(hotelService.listarTodos()).thenReturn(List.of(dto));

        mockMvc.perform(get("/api/v1/hoteles")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id", is(hotelId.toString())))
                .andExpect(jsonPath("$[0].nombre", is("Hotel Sol")))
                .andExpect(jsonPath("$[0].direccion", is("Av. El Sol 123")));
    }

    @Test
    @DisplayName("POST /api/v1/hoteles - Debe crear un hotel y retornar 201 Created")
    void debeCrearHotel() throws Exception {
        UUID hotelId = UUID.randomUUID();
        HotelRequestDTO request = new HotelRequestDTO(
                "Hotel Miraflores",
                "Calle Las Flores 456",
                List.of()
        );

        HotelResponseDTO response = new HotelResponseDTO(
                hotelId,
                "Hotel Miraflores",
                "Calle Las Flores 456",
                List.of()
        );

        when(hotelService.crearHotel(any(HotelRequestDTO.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/hoteles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id", is(hotelId.toString())))
                .andExpect(jsonPath("$.nombre", is("Hotel Miraflores")))
                .andExpect(jsonPath("$.direccion", is("Calle Las Flores 456")));
    }
}
