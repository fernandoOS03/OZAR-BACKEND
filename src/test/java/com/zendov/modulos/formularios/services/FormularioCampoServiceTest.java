package com.zendov.modulos.formularios.services;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.ArrayList;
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
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.modulos.formularios.dtos.FormularioCampoBulkItemDTO;
import com.zendov.modulos.formularios.dtos.FormularioCampoRequestDTO;
import com.zendov.modulos.formularios.dtos.FormularioCampoResponseDTO;
import com.zendov.modulos.formularios.entities.FormularioCampoEntity;
import com.zendov.modulos.formularios.enums.TipoCampoEnum;
import com.zendov.modulos.formularios.repositories.FormularioCampoRepository;
import com.zendov.modulos.formularios.repositories.PlantillaCampoRepository;

@ExtendWith(MockitoExtension.class)
class FormularioCampoServiceTest {

        @Mock
        private FormularioCampoRepository repository;

        @Mock
        private PlantillaCampoRepository plantillaRepository;

        @InjectMocks
        private FormularioCampoService service;

        private final ObjectMapper objectMapper = new ObjectMapper();

        private FormularioCampoRequestDTO dto(String llave, TipoCampoEnum tipo, List<String> opciones,
                        String reglasJson) {
                try {
                        return new FormularioCampoRequestDTO(
                                        llave,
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

        private FormularioCampoRequestDTO dto(TipoCampoEnum tipo, List<String> opciones, String reglasJson) {
                return dto("campo_test", tipo, opciones, reglasJson);
        }

        private void stubSaveAll() {
                when(repository.saveAll(any())).thenAnswer(inv -> {
                        Iterable<FormularioCampoEntity> batch = inv.getArgument(0);
                        List<FormularioCampoEntity> saved = new ArrayList<>();
                        batch.forEach(saved::add);
                        return saved;
                });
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
                                () -> service.crearCampo(
                                                dto(TipoCampoEnum.SELECT, null, "{\"dataSource\": \"ALIENS\"}")));
                assertTrue(ex.getMessage().contains("ALIENS"));
        }

        @Test
        void documentoNoExigeOpciones() {
                when(repository.existsByLlave(any())).thenReturn(false);
                when(repository.save(any(FormularioCampoEntity.class)))
                                .thenAnswer(inv -> inv.getArgument(0));

                assertTrue(service.crearCampo(dto(TipoCampoEnum.DOCUMENTO, null, null)) != null);
        }

        @Test
        void fileYScaleEstanInhabilitados() {
                when(repository.existsByLlave(any())).thenReturn(false);

                BadRequestException exFile = assertThrows(BadRequestException.class,
                                () -> service.crearCampo(dto(TipoCampoEnum.FILE, null, null)));
                assertTrue(exFile.getMessage().contains("no está disponible actualmente"));

                BadRequestException exScale = assertThrows(BadRequestException.class,
                                () -> service.crearCampo(dto(TipoCampoEnum.SCALE, null, null)));
                assertTrue(exScale.getMessage().contains("no está disponible actualmente"));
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

        @Test
        void loteCreaTodosLosCamposConOrdenSecuencial() {
                FormularioCampoEntity ultimo = new FormularioCampoEntity();
                ultimo.setOrden(3);
                when(repository.existsByLlave(any())).thenReturn(false);
                when(repository.findTopByOrderByOrdenDesc()).thenReturn(ultimo);
                stubSaveAll();

                List<FormularioCampoResponseDTO> res = service.crearCamposEnLote(List.of(
                                dto("campo_1", TipoCampoEnum.TEXT, List.of(), null),
                                dto("campo_2", TipoCampoEnum.EMAIL, null, null)));

                assertEquals(2, res.size());
                assertEquals("campo_1", res.get(0).llave());
                assertEquals("campo_2", res.get(1).llave());
                assertEquals(4, res.get(0).orden());
                assertEquals(5, res.get(1).orden());
        }

        @Test
        void loteConLlaveDuplicadaRechazado() {
                BadRequestException ex = assertThrows(BadRequestException.class,
                                () -> service.crearCamposEnLote(List.of(
                                                dto("duplicada", TipoCampoEnum.TEXT, null, null),
                                                dto("duplicada", TipoCampoEnum.EMAIL, null, null))));
                assertTrue(ex.getMessage().contains("duplicada"));
                verify(repository, never()).save(any(FormularioCampoEntity.class));
        }

        @Test
        void loteConLlaveExistenteEnDbRechazado() {
                when(repository.existsByLlave("existente")).thenReturn(true);

                BadRequestException ex = assertThrows(BadRequestException.class,
                                () -> service.crearCamposEnLote(
                                                List.of(dto("existente", TipoCampoEnum.TEXT, null, null))));
                assertTrue(ex.getMessage().contains("existente"));
                verify(repository, never()).save(any(FormularioCampoEntity.class));
        }

        @Test
        void loteConSelectSinOpcionesRechazado() {
                when(repository.existsByLlave(any())).thenReturn(false);

                BadRequestException ex = assertThrows(BadRequestException.class,
                                () -> service.crearCamposEnLote(List.of(
                                                dto("campo_ok", TipoCampoEnum.TEXT, null, null),
                                                dto("campo_sel", TipoCampoEnum.SELECT, null, null))));
                assertTrue(ex.getMessage().contains("SELECT"));
                verify(repository, never()).save(any(FormularioCampoEntity.class));
        }

        @Test
        void loteConDataSourceInvalidoRechazado() {
                when(repository.existsByLlave(any())).thenReturn(false);

                BadRequestException ex = assertThrows(BadRequestException.class,
                                () -> service.crearCamposEnLote(
                                                List.of(dto("campo_sel", TipoCampoEnum.SELECT, List.of(),
                                                                "{\"dataSource\": \"ALIENS\"}"))));
                assertTrue(ex.getMessage().contains("ALIENS"));
                verify(repository, never()).save(any(FormularioCampoEntity.class));
        }

        @Test
        void loteVacioRechazado() {
                BadRequestException ex = assertThrows(BadRequestException.class,
                                () -> service.crearCamposEnLote(List.of()));
                assertTrue(ex.getMessage().contains("campo"));
                verify(repository, never()).save(any(FormularioCampoEntity.class));
        }

        @Test
        void actualizarCamposEnLoteExitoso() {
                FormularioCampoBulkItemDTO item1 = new FormularioCampoBulkItemDTO(
                                UUID.randomUUID(), "campo_1", "Campo Uno", TipoCampoEnum.TEXT, true, null, 1, null);
                FormularioCampoBulkItemDTO item2 = new FormularioCampoBulkItemDTO(
                                null, "campo_2", "Campo Dos", TipoCampoEnum.NUMBER, false, null, 2, null);

                when(repository.findById(any())).thenReturn(Optional.empty());
                when(repository.findByLlave(any())).thenReturn(Optional.empty());
                stubSaveAll();

                List<FormularioCampoResponseDTO> res = service.actualizarCamposEnLote(List.of(item1, item2));

                assertEquals(2, res.size());
                assertEquals("campo_1", res.get(0).llave());
                assertEquals("campo_2", res.get(1).llave());
        }

        @Test
        void actualizarCamposEnLoteConIdTemporalYUuidExitoso() {
                UUID idExistente = UUID.randomUUID();
                FormularioCampoEntity entityExistente = new FormularioCampoEntity();
                entityExistente.setId(idExistente);
                entityExistente.setLlave("campo_existente");

                when(repository.findById(idExistente)).thenReturn(Optional.of(entityExistente));
                when(repository.findByLlave("campo_nuevo")).thenReturn(Optional.empty());
                stubSaveAll();

                // item1 tiene UUID real de DB, item2 tiene ID temporal generado por frontend
                // (p. ej. "q_1791052794888_19")
                FormularioCampoBulkItemDTO item1 = new FormularioCampoBulkItemDTO(
                                idExistente.toString(), "campo_existente", "Existente", TipoCampoEnum.TEXT, true, null,
                                1, null);
                FormularioCampoBulkItemDTO item2 = new FormularioCampoBulkItemDTO(
                                "q_1791052794888_19", "campo_nuevo", "Nuevo", TipoCampoEnum.TEXT, false, null, 2, null);

                List<FormularioCampoResponseDTO> res = service.actualizarCamposEnLote(List.of(item1, item2));

                assertEquals(2, res.size());
                assertEquals(idExistente, res.get(0).id());
                assertEquals("campo_nuevo", res.get(1).llave());
                verify(repository).findById(idExistente);
                verify(repository).findByLlave("campo_nuevo");
        }

        @Test
        void actualizarCamposEnLoteConOpcionesCompuestasJson() throws Exception {
                JsonNode opcionesGrid = objectMapper.readTree("""
                                {"filas":["Fila 1","Fila 2"],"columnas":["Columna 1","Columna 2"]}
                                """);
                FormularioCampoBulkItemDTO gridItem = new FormularioCampoBulkItemDTO(
                                "temp_grid_1", "satisfaccion_matriz", "Matriz de Satisfacción",
                                TipoCampoEnum.GRID_RADIO, false, opcionesGrid, 1, null);

                when(repository.findByLlave("satisfaccion_matriz")).thenReturn(Optional.empty());
                stubSaveAll();

                List<FormularioCampoResponseDTO> res = service.actualizarCamposEnLote(List.of(gridItem));

                assertEquals(1, res.size());
                assertEquals(opcionesGrid, res.get(0).opciones());
        }

        @Test
        void actualizarCampoIndividualConIdTemporalActualizaExistentePorLlave() throws Exception {
                JsonNode opcionesGenero = objectMapper.readTree("""
                                ["FEMENINO", "MASCULINO", "PONY"]
                                """);
                FormularioCampoEntity generoEntity = new FormularioCampoEntity();
                generoEntity.setId(UUID.randomUUID());
                generoEntity.setLlave("genero");
                generoEntity.setEtiqueta("Género");
                generoEntity.setTipo(TipoCampoEnum.SELECT);

                when(repository.findByLlave("genero")).thenReturn(Optional.of(generoEntity));
                when(repository.save(any(FormularioCampoEntity.class))).thenAnswer(inv -> inv.getArgument(0));

                FormularioCampoRequestDTO request = new FormularioCampoRequestDTO(
                                "genero", "Género", TipoCampoEnum.SELECT, true, opcionesGenero, 1, null);

                // Simulamos la llamada PUT /api/v1/formularios/campos/q_1791055203628_1
                FormularioCampoResponseDTO res = service.actualizarCampo("q_1791055203628_1", request);

                assertEquals("genero", res.llave());
                assertEquals(opcionesGenero, res.opciones());
                verify(repository).findByLlave("genero");
        }

        @Test
        void actualizarCampoIndividualConIdTemporalCreaNuevoSiNoExiste() {
                when(repository.findByLlave("nro_documento")).thenReturn(Optional.empty());
                when(repository.existsByLlave("nro_documento")).thenReturn(false);
                when(repository.save(any(FormularioCampoEntity.class))).thenAnswer(inv -> inv.getArgument(0));

                FormularioCampoRequestDTO request = new FormularioCampoRequestDTO(
                                "nro_documento", "Número de Documento", TipoCampoEnum.TEXT, true, null, 2, null);

                // Simulamos la llamada PUT /api/v1/formularios/campos/q_1791055203628_2 para
                // nuevo documento
                FormularioCampoResponseDTO res = service.actualizarCampo("q_1791055203628_2", request);

                assertEquals("nro_documento", res.llave());
                verify(repository).save(any(FormularioCampoEntity.class));
        }

        @Test
        void eliminarCampoConIdTemporalNoFalla() {
                when(repository.findByLlave("q_1791055203628_1")).thenReturn(Optional.empty());

                // Debe ejecutarse de manera idempotente sin arrojar excepción
                org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> service.eliminarCampo("q_1791055203628_1"));
        }

        // ── Validaciones de reglas condicionales ──

        @Test
        void campoNoPuedeDependerDeSiMismo() throws Exception {
                JsonNode reglaCondicional = objectMapper.readTree("""
                                {
                                    "condicion": {
                                        "campoPadreLlave": "mi_campo",
                                        "operador": "EQUALS",
                                        "valorEsperado": "SI"
                                    }
                                }
                                """);
                FormularioCampoRequestDTO dto = new FormularioCampoRequestDTO(
                                "mi_campo", "Mi Campo", TipoCampoEnum.TEXT, false, null, 1, reglaCondicional);

                BadRequestException ex = assertThrows(BadRequestException.class,
                                () -> service.crearCampo(dto));
                assertTrue(ex.getMessage().contains("no puede depender de sí mismo"));
        }

        @Test
        void preguntaPadreDebeTenerOrdenMenor() throws Exception {
                JsonNode reglaCondicional = objectMapper.readTree("""
                                {
                                    "condicion": {
                                        "campoPadreLlave": "campo_padre",
                                        "operador": "EQUALS",
                                        "valorEsperado": "SI"
                                    }
                                }
                                """);
                FormularioCampoBulkItemDTO padre = new FormularioCampoBulkItemDTO(
                                null, "campo_padre", "Padre", TipoCampoEnum.RADIO, true, List.of("SI", "NO"), 5, null);
                FormularioCampoBulkItemDTO hijo = new FormularioCampoBulkItemDTO(
                                null, "campo_hijo", "Hijo", TipoCampoEnum.TEXT, false, null, 3, reglaCondicional);

                BadRequestException ex = assertThrows(BadRequestException.class,
                                () -> service.actualizarCamposEnLote(List.of(padre, hijo)));
                assertTrue(ex.getMessage().contains("orden menor"));
        }

        @Test
        void preguntaDependienteDebePertenecerAlMismoGrupo() throws Exception {
                JsonNode reglaPadre = objectMapper.readTree("{\"grupo\": \"salud\"}");
                JsonNode reglaHijo = objectMapper.readTree("""
                                {
                                    "grupo": "transporte",
                                    "condicion": {
                                        "campoPadreLlave": "campo_padre",
                                        "operador": "EQUALS",
                                        "valorEsperado": "SI"
                                    }
                                }
                                """);

                FormularioCampoBulkItemDTO padre = new FormularioCampoBulkItemDTO(
                                null, "campo_padre", "Padre", TipoCampoEnum.RADIO, true, List.of("SI", "NO"), 1,
                                reglaPadre);
                FormularioCampoBulkItemDTO hijo = new FormularioCampoBulkItemDTO(
                                null, "campo_hijo", "Hijo", TipoCampoEnum.TEXT, false, null, 2, reglaHijo);

                BadRequestException ex = assertThrows(BadRequestException.class,
                                () -> service.actualizarCamposEnLote(List.of(padre, hijo)));
                assertTrue(ex.getMessage().contains("mismo grupo"));
        }

        @Test
        void preguntaDependienteEnMismoGrupoYOrdenCorrectoPasa() throws Exception {
                JsonNode reglaPadre = objectMapper.readTree("{\"grupo\": \"salud\"}");
                JsonNode reglaHijo = objectMapper.readTree("""
                                {
                                    "grupo": "salud",
                                    "condicion": {
                                        "campoPadreLlave": "campo_padre",
                                        "operador": "EQUALS",
                                        "valorEsperado": "SI"
                                    }
                                }
                                """);

                FormularioCampoBulkItemDTO padre = new FormularioCampoBulkItemDTO(
                                null, "campo_padre", "Padre", TipoCampoEnum.RADIO, true, List.of("SI", "NO"), 1,
                                reglaPadre);
                FormularioCampoBulkItemDTO hijo = new FormularioCampoBulkItemDTO(
                                null, "campo_hijo", "Hijo", TipoCampoEnum.TEXT, false, null, 2, reglaHijo);

                when(repository.findByLlave(any())).thenReturn(Optional.empty());
                stubSaveAll();

                assertDoesNotThrow(() -> service.actualizarCamposEnLote(List.of(padre, hijo)));
        }

        @Test
        void patronRegexExcede500CaracteresLanzaBadRequestException() {
                when(repository.existsByLlave(any())).thenReturn(false);
                String longPattern = "a".repeat(501);
                String reglaJson = "{\"pattern\": \"" + longPattern + "\"}";

                BadRequestException ex = assertThrows(BadRequestException.class,
                                () -> service.crearCampo(dto("campo_regex_largo", TipoCampoEnum.TEXT, null, reglaJson)));
                assertTrue(ex.getMessage().contains("500 caracteres"));
        }

        @Test
        void patronRegexInvalidoLanzaBadRequestException() {
                when(repository.existsByLlave(any())).thenReturn(false);
                String reglaJson = "{\"pattern\": \"[a-z\"}";

                BadRequestException ex = assertThrows(BadRequestException.class,
                                () -> service.crearCampo(dto("campo_regex_invalido", TipoCampoEnum.TEXT, null, reglaJson)));
                assertTrue(ex.getMessage().contains("inválido"));
        }
}
