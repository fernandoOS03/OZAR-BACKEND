package com.zendov.modulos.notificaciones.controllers;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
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
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.zendov.modulos.notificaciones.dtos.PlantillaNotificacionRequestDTO;
import com.zendov.modulos.notificaciones.dtos.PlantillaNotificacionResponseDTO;
import com.zendov.modulos.notificaciones.services.PlantillaNotificacionService;
import com.zendov.shared.enums.CanalNotificacionEnum;
import com.zendov.shared.enums.TipoDisparadorEnum;

@ExtendWith(MockitoExtension.class)
class PlantillaNotificacionControllerTest {

        private MockMvc mockMvc;

        @Mock
        private PlantillaNotificacionService plantillaNotificacionService;

        private PlantillaNotificacionController controller;

        private ObjectMapper objectMapper;

        @BeforeEach
        void setUp() {
                controller = new PlantillaNotificacionController(plantillaNotificacionService);
                mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
                objectMapper = new ObjectMapper();
                objectMapper.registerModule(new JavaTimeModule());
        }

        private PlantillaNotificacionResponseDTO crearResponseEjemplo(UUID id, CanalNotificacionEnum canal,
                        TipoDisparadorEnum disp) {
                return PlantillaNotificacionResponseDTO.builder()
                                .id(id)
                                .tipoDisparador(disp)
                                .canalNotificacion(canal)
                                .activa(true)
                                .asunto("Asunto de prueba")
                                .cuerpo("<p>Cuerpo de prueba</p>")
                                .incluirResumen(true)
                                .incluirPautas(false)
                                .textoPautas(null)
                                .adjuntarBoleto(true)
                                .incluirEnlaceBoleto(true)
                                .fechaActualizacion(LocalDateTime.now())
                                .build();
        }

        // =========================================================================
        // 1. Selector de Canales: /canales
        // =========================================================================

        @Test
        @DisplayName("GET /api/v1/notificaciones/plantillas/canales retorna [EMAIL, WHATSAPP]")
        void listarCanales_RutaNotificaciones() throws Exception {
                mockMvc.perform(get("/api/v1/notificaciones/plantillas/canales"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$", hasSize(2)))
                                .andExpect(jsonPath("$", containsInAnyOrder("EMAIL", "WHATSAPP")));
        }

        @Test
        @DisplayName("GET /api/v1/correos/plantillas/canales retorna [EMAIL, WHATSAPP] para compatibilidad frontend")
        void listarCanales_RutaCorreosRetrocompatibilidad() throws Exception {
                mockMvc.perform(get("/api/v1/correos/plantillas/canales"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$", hasSize(2)))
                                .andExpect(jsonPath("$", containsInAnyOrder("EMAIL", "WHATSAPP")));
        }

        // =========================================================================
        // 2. Disparadores: /disparadores (debe incluir ENTREGA_BOLETO)
        // =========================================================================

        @Test
        @DisplayName("GET /api/v1/notificaciones/plantillas/disparadores incluye ENTREGA_BOLETO")
        void listarDisparadores_IncluyeEntregaBoleto() throws Exception {
                mockMvc.perform(get("/api/v1/notificaciones/plantillas/disparadores"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$", hasItem("ENTREGA_BOLETO")))
                                .andExpect(jsonPath("$", hasItem("REGISTRO_INICIAL")))
                                .andExpect(jsonPath("$", hasItem("CONFIRMACION_TRANSPORTE")))
                                .andExpect(jsonPath("$", hasItem("CONFIRMACION_FINAL")))
                                .andExpect(jsonPath("$", hasItem("CONFIRMACION_PAGO")));
        }

        @Test
        @DisplayName("GET /api/v1/correos/plantillas/disparadores incluye ENTREGA_BOLETO por ruta retrocompatible")
        void listarDisparadores_RutaCorreosRetrocompatibilidad() throws Exception {
                mockMvc.perform(get("/api/v1/correos/plantillas/disparadores"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$", hasItem("ENTREGA_BOLETO")));
        }

        // =========================================================================
        // 3. Listar Todas y por ID
        // =========================================================================

        @Test
        @DisplayName("GET /api/v1/notificaciones/plantillas lista todas y mapea cuerpoHtml retrocompatible")
        void listarTodas_RutaNotificaciones() throws Exception {
                UUID id = UUID.randomUUID();
                when(plantillaNotificacionService.listarTodas()).thenReturn(List.of(
                                crearResponseEjemplo(id, CanalNotificacionEnum.EMAIL,
                                                TipoDisparadorEnum.REGISTRO_INICIAL)));

                mockMvc.perform(get("/api/v1/notificaciones/plantillas"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$", hasSize(1)))
                                .andExpect(jsonPath("$[0].id", is(id.toString())))
                                .andExpect(jsonPath("$[0].canalNotificacion", is("EMAIL")))
                                .andExpect(jsonPath("$[0].tipoDisparador", is("REGISTRO_INICIAL")))
                                .andExpect(jsonPath("$[0].cuerpo", is("<p>Cuerpo de prueba</p>")))
                                .andExpect(jsonPath("$[0].cuerpoHtml", is("<p>Cuerpo de prueba</p>")))
                                .andExpect(jsonPath("$[0].adjuntarBoleto", is(true)))
                                .andExpect(jsonPath("$[0].incluirEnlaceBoleto", is(true)));
        }

        @Test
        @DisplayName("GET /api/v1/correos/plantillas lista todas por ruta retrocompatible")
        void listarTodas_RutaCorreos() throws Exception {
                UUID id = UUID.randomUUID();
                when(plantillaNotificacionService.listarTodas()).thenReturn(List.of(
                                crearResponseEjemplo(id, CanalNotificacionEnum.EMAIL,
                                                TipoDisparadorEnum.REGISTRO_INICIAL)));

                mockMvc.perform(get("/api/v1/correos/plantillas"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$", hasSize(1)))
                                .andExpect(jsonPath("$[0].id", is(id.toString())));
        }

        @Test
        @DisplayName("GET /api/v1/notificaciones/plantillas/{id} obtiene por ID")
        void obtenerPorId() throws Exception {
                UUID id = UUID.randomUUID();
                when(plantillaNotificacionService.obtenerPorId(id)).thenReturn(
                                crearResponseEjemplo(id, CanalNotificacionEnum.WHATSAPP,
                                                TipoDisparadorEnum.ENTREGA_BOLETO));

                mockMvc.perform(get("/api/v1/notificaciones/plantillas/{id}", id))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.id", is(id.toString())))
                                .andExpect(jsonPath("$.canalNotificacion", is("WHATSAPP")))
                                .andExpect(jsonPath("$.tipoDisparador", is("ENTREGA_BOLETO")))
                                .andExpect(jsonPath("$.adjuntarBoleto", is(true)))
                                .andExpect(jsonPath("$.incluirEnlaceBoleto", is(true)));
        }

        // =========================================================================
        // 4. Filtros por Canal y por Disparador
        // =========================================================================

        @Test
        @DisplayName("GET /api/v1/notificaciones/plantillas/canal/WHATSAPP filtra por canal")
        void listarPorCanal() throws Exception {
                UUID id = UUID.randomUUID();
                when(plantillaNotificacionService.listarPorCanal(CanalNotificacionEnum.WHATSAPP)).thenReturn(List.of(
                                crearResponseEjemplo(id, CanalNotificacionEnum.WHATSAPP,
                                                TipoDisparadorEnum.CONFIRMACION_FINAL)));

                mockMvc.perform(get("/api/v1/notificaciones/plantillas/canal/{canal}", "WHATSAPP"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$", hasSize(1)))
                                .andExpect(jsonPath("$[0].canalNotificacion", is("WHATSAPP")));
        }

        @Test
        @DisplayName("GET /api/v1/notificaciones/plantillas/disparador/ENTREGA_BOLETO filtra por disparador")
        void listarPorDisparador() throws Exception {
                UUID id = UUID.randomUUID();
                when(plantillaNotificacionService.listarPorDisparador(TipoDisparadorEnum.ENTREGA_BOLETO))
                                .thenReturn(List.of(
                                                crearResponseEjemplo(id, CanalNotificacionEnum.EMAIL,
                                                                TipoDisparadorEnum.ENTREGA_BOLETO)));

                mockMvc.perform(get("/api/v1/notificaciones/plantillas/disparador/{disparador}", "ENTREGA_BOLETO"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$", hasSize(1)))
                                .andExpect(jsonPath("$[0].tipoDisparador", is("ENTREGA_BOLETO")));
        }

        // =========================================================================
        // 5. Creación (POST) con soporte nuevo y retrocompatible
        // =========================================================================

        @Test
        @DisplayName("POST /api/v1/notificaciones/plantillas crea plantilla con canalNotificacion y boletos")
        void crear_RutaNotificaciones() throws Exception {
                UUID id = UUID.randomUUID();
                PlantillaNotificacionRequestDTO request = PlantillaNotificacionRequestDTO.builder()
                                .tipoDisparador(TipoDisparadorEnum.ENTREGA_BOLETO)
                                .canalNotificacion(CanalNotificacionEnum.EMAIL)
                                .activa(true)
                                .asunto("Tu entrada para el evento")
                                .cuerpo("<p>Descarga tu entrada</p>")
                                .adjuntarBoleto(true)
                                .incluirEnlaceBoleto(true)
                                .build();

                when(plantillaNotificacionService.crear(any(PlantillaNotificacionRequestDTO.class))).thenReturn(
                                crearResponseEjemplo(id, CanalNotificacionEnum.EMAIL,
                                                TipoDisparadorEnum.ENTREGA_BOLETO));

                mockMvc.perform(post("/api/v1/notificaciones/plantillas")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.id", is(id.toString())))
                                .andExpect(jsonPath("$.adjuntarBoleto", is(true)))
                                .andExpect(jsonPath("$.incluirEnlaceBoleto", is(true)));

                verify(plantillaNotificacionService).crear(any(PlantillaNotificacionRequestDTO.class));
        }

        @Test
        @DisplayName("POST /api/v1/correos/plantillas recibe payload clásico con cuerpoHtml")
        void crear_RutaCorreosConCuerpoHtml() throws Exception {
                UUID id = UUID.randomUUID();
                String jsonPayload = """
                                {
                                    "tipoDisparador": "REGISTRO_INICIAL",
                                    "asunto": "Bienvenido",
                                    "cuerpoHtml": "<h1>Hola</h1>",
                                    "activa": true,
                                    "incluirResumen": true
                                }
                                """;

                when(plantillaNotificacionService.crear(any(PlantillaNotificacionRequestDTO.class))).thenReturn(
                                crearResponseEjemplo(id, CanalNotificacionEnum.EMAIL,
                                                TipoDisparadorEnum.REGISTRO_INICIAL));

                mockMvc.perform(post("/api/v1/correos/plantillas")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(jsonPayload))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.id", is(id.toString())));

                verify(plantillaNotificacionService).crear(any(PlantillaNotificacionRequestDTO.class));
        }

        // =========================================================================
        // 6. Actualización (PUT) y Eliminación (DELETE)
        // =========================================================================

        @Test
        @DisplayName("PUT /api/v1/notificaciones/plantillas/{id} actualiza plantilla")
        void actualizar() throws Exception {
                UUID id = UUID.randomUUID();
                PlantillaNotificacionRequestDTO request = PlantillaNotificacionRequestDTO.builder()
                                .tipoDisparador(TipoDisparadorEnum.CONFIRMACION_FINAL)
                                .canalNotificacion(CanalNotificacionEnum.WHATSAPP)
                                .activa(true)
                                .asunto("Confirmado")
                                .cuerpo("Hola {{nombre_participante}}")
                                .adjuntarBoleto(false)
                                .incluirEnlaceBoleto(true)
                                .build();

                when(plantillaNotificacionService.actualizar(eq(id), any(PlantillaNotificacionRequestDTO.class)))
                                .thenReturn(
                                                crearResponseEjemplo(id, CanalNotificacionEnum.WHATSAPP,
                                                                TipoDisparadorEnum.CONFIRMACION_FINAL));

                mockMvc.perform(put("/api/v1/notificaciones/plantillas/{id}", id)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.id", is(id.toString())));

                verify(plantillaNotificacionService).actualizar(eq(id), any(PlantillaNotificacionRequestDTO.class));
        }

        @Test
        @DisplayName("DELETE /api/v1/notificaciones/plantillas/{id} y /api/v1/correos/plantillas/{id} eliminan plantilla")
        void eliminar() throws Exception {
                UUID id = UUID.randomUUID();
                doNothing().when(plantillaNotificacionService).eliminar(id);

                mockMvc.perform(delete("/api/v1/notificaciones/plantillas/{id}", id))
                                .andExpect(status().isNoContent());

                mockMvc.perform(delete("/api/v1/correos/plantillas/{id}", id))
                                .andExpect(status().isNoContent());

                verify(plantillaNotificacionService, org.mockito.Mockito.times(2)).eliminar(id);
        }

        // =========================================================================
        // 7. Preview: Retorna tanto 'preview' como 'html'
        // =========================================================================

        @Test
        @DisplayName("GET /api/v1/notificaciones/plantillas/preview/{id} retorna claves 'preview' y 'html' para retrocompatibilidad")
        void preview_RetornaAmbasClaves() throws Exception {
                UUID id = UUID.randomUUID();
                when(plantillaNotificacionService.previewConEjemplo(id)).thenReturn("<h1>Preview Renderizado</h1>");

                mockMvc.perform(get("/api/v1/notificaciones/plantillas/preview/{id}", id))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.preview", is("<h1>Preview Renderizado</h1>")))
                                .andExpect(jsonPath("$.html", is("<h1>Preview Renderizado</h1>")));

                mockMvc.perform(get("/api/v1/correos/plantillas/preview/{id}", id))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.preview", is("<h1>Preview Renderizado</h1>")))
                                .andExpect(jsonPath("$.html", is("<h1>Preview Renderizado</h1>")));
        }
}
