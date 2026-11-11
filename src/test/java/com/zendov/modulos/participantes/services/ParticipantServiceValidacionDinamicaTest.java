package com.zendov.modulos.participantes.services;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.multitenancy.TenantMigrationService;
import com.zendov.core.security.SecurityHelper;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.formularios.entities.FormularioCampoEntity;
import com.zendov.modulos.formularios.enums.TipoCampoEnum;
import com.zendov.modulos.formularios.repositories.FormularioCampoRepository;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.viajes.services.ViajeService;
import com.zendov.shared.services.CatalogoService;
import com.zendov.shared.services.CatalogoService.TipoDocumento;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;

/**
 * Prueba el corazón del mapeo de preguntas: validación de respuestas dinámicas
 * (case-insensitive para género, documento contra catálogo, países, email y
 * fechas).
 */
@ExtendWith(MockitoExtension.class)
class ParticipantServiceValidacionDinamicaTest {

    @Mock
    private ParticipantRepository participantRepository;
    @Mock
    private ViajeService viajeService;
    @Mock
    private SecurityHelper securityHelper;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private EventoRepository eventoRepository;
    @Mock
    private FormularioCampoRepository formularioCampoRepository;
    @Mock
    private ParticipantStateContextService participantStateContextService;
    @Mock
    private CatalogoService catalogoService;
    @Mock
    private TenantMigrationService tenantMigrationService;

    private ParticipantService service;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        service = new ParticipantService(
                participantRepository,
                viajeService,
                securityHelper,
                applicationEventPublisher,
                eventoRepository,
                formularioCampoRepository,
                participantStateContextService,
                catalogoService,
                tenantMigrationService);
    }

    private FormularioCampoEntity campo(String llave, TipoCampoEnum tipo, boolean requerido,
            List<String> opciones, String reglasJson) throws Exception {
        FormularioCampoEntity entity = new FormularioCampoEntity();
        entity.setLlave(llave);
        entity.setEtiqueta(llave);
        entity.setTipo(tipo);
        entity.setRequerido(requerido);
        entity.setOpciones(opciones == null ? List.of() : opciones);
        entity.setReglasValidacion(reglasJson == null ? null : objectMapper.readTree(reglasJson));
        return entity;
    }

    private void validar(Map<String, Object> respuestas, FormularioCampoEntity... campos) {
        org.mockito.Mockito.lenient().when(formularioCampoRepository.findAllByOrderByOrdenAsc()).thenReturn(List.of(campos));
        ReflectionTestUtils.invokeMethod(service, "validarRespuestasDinamicas", respuestas);
    }

    // ── Género: match case-insensitive contra opciones UPPERCASE ──

    @Test
    void generoEnMinusculasEsAceptado() throws Exception {
        FormularioCampoEntity genero = campo("genero", TipoCampoEnum.SELECT, true,
                List.of("FEMENINO", "MASCULINO", "PREFIERO_NO_DECIRLO"), null);

        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("genero", "femenino");
        assertDoesNotThrow(() -> validar(respuestas, genero));
    }

    @Test
    void generoInvalidoEsRechazado() throws Exception {
        FormularioCampoEntity genero = campo("genero", TipoCampoEnum.SELECT, true,
                List.of("FEMENINO", "MASCULINO", "PREFIERO_NO_DECIRLO"), null);

        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("genero", "OTRO");
        assertThrows(BadRequestException.class, () -> validar(respuestas, genero));
    }

    // ── Requerido ──

    @Test
    void campoRequeridoFaltanteEsRechazado() throws Exception {
        FormularioCampoEntity nombres = campo("nombres", TipoCampoEnum.TEXT, true, null, null);
        assertThrows(BadRequestException.class, () -> validar(Map.of(), nombres));
    }

    // ── Documento compuesto contra catálogo ──

    @Test
    void documentoValidoPasa() throws Exception {
        FormularioCampoEntity documento = campo("documento", TipoCampoEnum.DOCUMENTO, true, null, null);
        when(catalogoService.tipoDocumentoPorCodigo("DNI"))
                .thenReturn(Optional.of(new TipoDocumento("DNI", "DNI", "^[0-9]{8}$", 8, 8,
                        "El DNI debe contener exactamente 8 dígitos numéricos.")));

        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("tipoDocumento", "DNI");
        respuestas.put("nroDocumento", "12345678");
        assertDoesNotThrow(() -> validar(respuestas, documento));
    }

    @Test
    void documentoConNumeroCortoEsRechazado() throws Exception {
        FormularioCampoEntity documento = campo("documento", TipoCampoEnum.DOCUMENTO, true, null, null);
        when(catalogoService.tipoDocumentoPorCodigo("DNI"))
                .thenReturn(Optional.of(new TipoDocumento("DNI", "DNI", "^[0-9]{8}$", 8, 8,
                        "El DNI debe contener exactamente 8 dígitos numéricos.")));

        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("tipoDocumento", "DNI");
        respuestas.put("nroDocumento", "123");
        BadRequestException ex = assertThrows(BadRequestException.class, () -> validar(respuestas, documento));
        org.junit.jupiter.api.Assertions.assertTrue(ex.getMessage().contains("8 dígitos"));
    }

    @Test
    void documentoSinTipoSeleccionadoEsRechazado() throws Exception {
        FormularioCampoEntity documento = campo("documento", TipoCampoEnum.DOCUMENTO, true, null, null);

        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("nroDocumento", "12345678");
        assertThrows(BadRequestException.class, () -> validar(respuestas, documento));
    }

    // ── País contra catálogo (dataSource COUNTRIES) ──

    @Test
    void paisDeDataSourceValidoPasa() throws Exception {
        FormularioCampoEntity pais = campo("pais", TipoCampoEnum.SELECT, true, List.of(),
                "{\"dataSource\": \"COUNTRIES\"}");
        when(catalogoService.esPaisValido("PE")).thenReturn(true);

        assertDoesNotThrow(() -> validar(Map.of("pais", "PE"), pais));
    }

    @Test
    void paisInexistenteEsRechazado() throws Exception {
        FormularioCampoEntity pais = campo("pais", TipoCampoEnum.SELECT, true, List.of(),
                "{\"dataSource\": \"COUNTRIES\"}");
        when(catalogoService.esPaisValido(any())).thenReturn(false);

        assertThrows(BadRequestException.class, () -> validar(Map.of("pais", "ZZ"), pais));
    }

    // ── EMAIL y fechas ──

    @Test
    void emailInvalidoEsRechazado() throws Exception {
        FormularioCampoEntity email = campo("email", TipoCampoEnum.EMAIL, true, null, null);
        assertThrows(BadRequestException.class, () -> validar(Map.of("email", "no-es-un-email"), email));
    }

    @Test
    void fechaNacimientoFuturaEsRechazada() throws Exception {
        FormularioCampoEntity fecha = campo("fechaNacimiento", TipoCampoEnum.DATE, true, null, null);
        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("fechaNacimiento", "2999-01-01");
        assertThrows(BadRequestException.class, () -> validar(respuestas, fecha));
    }

    // ── Validaciones regex (tanto 'pattern' como 'regex') ──

    @Test
    void regexValidoPasa() throws Exception {
        FormularioCampoEntity campoCodigo = campo("codigo_postal", TipoCampoEnum.TEXT, true, null,
                "{\"regex\": \"^[0-9]{5}$\", \"errorMessage\": \"Debe tener 5 dígitos\"}");

        assertDoesNotThrow(() -> validar(Map.of("codigo_postal", "15001"), campoCodigo));
    }

    @Test
    void regexInvalidoEsRechazadoConMensajePersonalizado() throws Exception {
        FormularioCampoEntity campoCodigo = campo("codigo_postal", TipoCampoEnum.TEXT, true, null,
                "{\"regex\": \"^[0-9]{5}$\", \"errorMessage\": \"Debe tener 5 dígitos\"}");

        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> validar(Map.of("codigo_postal", "ABC"), campoCodigo));
        org.junit.jupiter.api.Assertions.assertTrue(ex.getMessage().contains("Debe tener 5 dígitos"));
    }

    // ── Opciones compuestas como objetos (value / label) ──

    @Test
    void opcionesComoObjetosLabelValueSonAceptadas() throws Exception {
        JsonNode opcionesJson = objectMapper.readTree("""
                [
                    {"label": "Opción A", "value": "A"},
                    {"label": "Opción B", "value": "B"}
                ]
                """);
        FormularioCampoEntity campoSelect = new FormularioCampoEntity();
        campoSelect.setLlave("preferencia");
        campoSelect.setEtiqueta("Preferencia");
        campoSelect.setTipo(TipoCampoEnum.SELECT);
        campoSelect.setRequerido(true);
        campoSelect.setOpciones(opcionesJson);

        assertDoesNotThrow(() -> validar(Map.of("preferencia", "A"), campoSelect));
        assertDoesNotThrow(() -> validar(Map.of("preferencia", "Opción B"), campoSelect));
    }

    // ── Preguntas concatenadas / condicionales ──

    @Test
    void preguntaCondicionalOcultaNoExigeRequeridoYPurgaRespuestaHuerfana() throws Exception {
        FormularioCampoEntity padre = campo("tiene_discapacidad", TipoCampoEnum.RADIO, true,
                List.of("Sí", "No"), null);
        padre.setOrden(1);

        String reglaCondicional = """
                {
                    "condicion": {
                        "campoPadreLlave": "tiene_discapacidad",
                        "operador": "EQUALS",
                        "valorEsperado": "Sí"
                    }
                }
                """;
        FormularioCampoEntity hijo = campo("detalle_discapacidad", TipoCampoEnum.TEXT, true,
                null, reglaCondicional);
        hijo.setOrden(2);

        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("tiene_discapacidad", "No");
        respuestas.put("detalle_discapacidad", "Texto huérfano residual");

        assertDoesNotThrow(() -> validar(respuestas, padre, hijo));
        // Se debe haber purgado la respuesta huérfana
        org.junit.jupiter.api.Assertions.assertFalse(respuestas.containsKey("detalle_discapacidad"));
    }

    @Test
    void preguntaCondicionalVisibleExigeRequeridoSiEstaVacio() throws Exception {
        FormularioCampoEntity padre = campo("tiene_discapacidad", TipoCampoEnum.RADIO, true,
                List.of("Sí", "No"), null);
        padre.setOrden(1);

        String reglaCondicional = """
                {
                    "condicion": {
                        "campoPadreLlave": "tiene_discapacidad",
                        "operador": "EQUALS",
                        "valorEsperado": "Sí"
                    }
                }
                """;
        FormularioCampoEntity hijo = campo("detalle_discapacidad", TipoCampoEnum.TEXT, true,
                null, reglaCondicional);
        hijo.setOrden(2);

        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("tiene_discapacidad", "Sí");

        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> validar(respuestas, padre, hijo));
        org.junit.jupiter.api.Assertions.assertTrue(ex.getMessage().contains("es obligatorio"));
    }

    @Test
    void preguntaCondicionalVisibleAceptaValorValidoConTildesOMinusculas() throws Exception {
        FormularioCampoEntity padre = campo("tiene_discapacidad", TipoCampoEnum.RADIO, true,
                List.of("Sí", "No"), null);
        padre.setOrden(1);

        String reglaCondicional = """
                {
                    "condicion": {
                        "campoPadreLlave": "tiene_discapacidad",
                        "operador": "EQUALS",
                        "valorEsperado": "Sí"
                    }
                }
                """;
        FormularioCampoEntity hijo = campo("detalle_discapacidad", TipoCampoEnum.TEXT, true,
                null, reglaCondicional);
        hijo.setOrden(2);

        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("tiene_discapacidad", "si"); // sin tilde y en minúscula
        respuestas.put("detalle_discapacidad", "Discapacidad motriz leve");

        assertDoesNotThrow(() -> validar(respuestas, padre, hijo));
        org.junit.jupiter.api.Assertions.assertEquals("Discapacidad motriz leve",
                respuestas.get("detalle_discapacidad"));
    }

    @Test
    void preguntaCondicionalConOperadorContainsParaCheckbox() throws Exception {
        FormularioCampoEntity padre = campo("intereses", TipoCampoEnum.CHECKBOX, true,
                List.of("MUSICA", "DEPORTES", "LECTURA"), null);
        padre.setOrden(1);

        String reglaCondicional = """
                {
                    "condicion": {
                        "campoPadreLlave": "intereses",
                        "operador": "CONTAINS",
                        "valorEsperado": "DEPORTES"
                    }
                }
                """;
        FormularioCampoEntity hijo = campo("deporte_favorito", TipoCampoEnum.TEXT, true,
                null, reglaCondicional);
        hijo.setOrden(2);

        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("intereses", List.of("MUSICA", "DEPORTES"));
        respuestas.put("deporte_favorito", "Fútbol");

        assertDoesNotThrow(() -> validar(respuestas, padre, hijo));
    }

    @Test
    void fechaHoraValidaYFormatoInvalido() throws Exception {
        FormularioCampoEntity campoDateTime = campo("fecha_llegada", TipoCampoEnum.DATETIME, true, null, null);

        Map<String, Object> ok = new HashMap<>();
        ok.put("fecha_llegada", "2026-11-01T14:30");
        assertDoesNotThrow(() -> validar(ok, campoDateTime));

        Map<String, Object> invalida = new HashMap<>();
        invalida.put("fecha_llegada", "fecha-invalida");
        assertThrows(BadRequestException.class, () -> validar(invalida, campoDateTime));
    }

    @Test
    void rangoFechaValidoYValidacionCronologica() throws Exception {
        FormularioCampoEntity campoRango = campo("rango_viaje", TipoCampoEnum.DATE_RANGE, true, null, null);

        Map<String, Object> ok = new HashMap<>();
        ok.put("rango_viaje", Map.of("inicio", "2026-11-01", "fin", "2026-11-05"));
        assertDoesNotThrow(() -> validar(ok, campoRango));

        Map<String, Object> okConHora = new HashMap<>();
        okConHora.put("rango_viaje", Map.of("inicio", "2026-11-01T10:00", "fin", "2026-11-05T18:00"));
        assertDoesNotThrow(() -> validar(okConHora, campoRango));

        Map<String, Object> invertido = new HashMap<>();
        invertido.put("rango_viaje", Map.of("inicio", "2026-11-05", "fin", "2026-11-01"));
        assertThrows(BadRequestException.class, () -> validar(invertido, campoRango));

        Map<String, Object> incompleto = new HashMap<>();
        incompleto.put("rango_viaje", Map.of("inicio", "2026-11-01"));
        assertThrows(BadRequestException.class, () -> validar(incompleto, campoRango));
    }

    @Test
    void respuestaCondicionalConSubPreguntaPorOpcionPermitidaYRequerida() throws Exception {
        String reglasJson = """
            {
                "configuracionCondicion": {
                    "condicionesPorOpcion": {
                        "Vegetariano": {
                            "labelPregunta": "¿Cuál alergia?",
                            "tipoRespuesta": "text",
                            "requerido": true
                        },
                        "Estándar": {
                            "tipoRespuesta": "none"
                        }
                    }
                }
            }
        """;
        FormularioCampoEntity campoMenu = campo("menu_opcion", TipoCampoEnum.SELECT, true, List.of("Vegetariano", "Estándar"), reglasJson);

        // Caso 1: Vegetariano con sub-respuesta provista -> OK
        Map<String, Object> respOk = new HashMap<>();
        respOk.put("menu_opcion", "Vegetariano");
        respOk.put("menu_opcion_adicional", "Gluten");
        assertDoesNotThrow(() -> validar(respOk, campoMenu));

        // Caso 2: Vegetariano sin sub-respuesta (requerida) -> Falla
        Map<String, Object> respFalta = new HashMap<>();
        respFalta.put("menu_opcion", "Vegetariano");
        assertThrows(BadRequestException.class, () -> validar(respFalta, campoMenu));

        // Caso 3: Estándar con residuo adicional -> Se sanitiza automáticamente
        Map<String, Object> respEstandar = new HashMap<>();
        respEstandar.put("menu_opcion", "Estándar");
        respEstandar.put("menu_opcion_adicional", "Dato residual");
        validar(respEstandar, campoMenu);
        org.junit.jupiter.api.Assertions.assertFalse(respEstandar.containsKey("menu_opcion_adicional"));
    }

    @Test
    void m09_reDoS_longitudMaximaParaRegexExcedida_lanzaBadRequestException() throws Exception {
        String reglasJson = """
            {
                "pattern": "^[0-9]+$"
            }
            """;
        FormularioCampoEntity campoTexto = campo("texto_regex", TipoCampoEnum.TEXT, true, null, reglasJson);

        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("texto_regex", "1".repeat(501));

        BadRequestException ex = assertThrows(BadRequestException.class, () -> validar(respuestas, campoTexto));
        assertTrue(ex.getMessage().contains("500 caracteres"));
    }

    @Test
    void m09_timeBoundedCharSequence_excedidoTimeout_lanzaRegexTimeoutException() throws Exception {
        com.zendov.shared.utils.TimeBoundedCharSequence seq =
                new com.zendov.shared.utils.TimeBoundedCharSequence("cadena-prueba", 1);
        Thread.sleep(10);
        assertThrows(com.zendov.shared.utils.TimeBoundedCharSequence.RegexTimeoutException.class,
                () -> seq.charAt(0));
    }

    @Test
    void m09_matchEquals_igualdadEstricta_noCoincidePorPrefijoNiSubfijo() throws Exception {
        String reglaHijo = """
            {
                "condicion": {
                    "campoPadreLlave": "asistencia",
                    "operador": "EQUALS",
                    "valorEsperado": "si"
                }
            }
            """;
        FormularioCampoEntity padre = campo("asistencia", TipoCampoEnum.TEXT, true, null, null);
        FormularioCampoEntity hijo = campo("motivo_asistencia", TipoCampoEnum.TEXT, true, null, reglaHijo);

        // Caso 1: valor padre es "s" (prefijo de "si") -> hijo NO debe ser visible, no se exige
        Map<String, Object> respPrefijo = new HashMap<>();
        respPrefijo.put("asistencia", "s");
        assertDoesNotThrow(() -> validar(respPrefijo, padre, hijo));

        // Caso 2: valor padre es "sin" ("si" es prefijo de "sin") -> hijo NO debe ser visible, no se exige
        Map<String, Object> respSubfijo = new HashMap<>();
        respSubfijo.put("asistencia", "sin");
        assertDoesNotThrow(() -> validar(respSubfijo, padre, hijo));

        // Caso 3: valor padre es "si" -> hijo SI es visible y por ser requerido debe fallar si falta
        Map<String, Object> respExacta = new HashMap<>();
        respExacta.put("asistencia", "si");
        assertThrows(BadRequestException.class, () -> validar(respExacta, padre, hijo));
    }

    @Test
    void m09_nroDocumentoNoString_lanzaBadRequestException() throws Exception {
        FormularioCampoEntity campoDoc = campo("doc", TipoCampoEnum.DOCUMENTO, true, null, null);
        org.mockito.Mockito.lenient().when(catalogoService.tipoDocumentoPorCodigo("DNI"))
                .thenReturn(Optional.of(new CatalogoService.TipoDocumento("DNI", "DNI", "\\d{8}", 8, 8, "Error")));

        Map<String, Object> respNumero = new HashMap<>();
        respNumero.put("tipoDocumento", "DNI");
        respNumero.put("nroDocumento", 12345678);

        BadRequestException ex = assertThrows(BadRequestException.class, () -> validar(respNumero, campoDoc));
        assertEquals("nroDocumento debe ser texto", ex.getMessage());

        Map<String, Object> respArray = new HashMap<>();
        respArray.put("tipoDocumento", "DNI");
        respArray.put("nroDocumento", List.of("12345678"));

        BadRequestException ex2 = assertThrows(BadRequestException.class, () -> validar(respArray, campoDoc));
        assertEquals("nroDocumento debe ser texto", ex2.getMessage());
    }

    @Test
    void m09_tipoDocumentoNoString_lanzaBadRequestException() throws Exception {
        FormularioCampoEntity campoDoc = campo("doc", TipoCampoEnum.DOCUMENTO, true, null, null);

        Map<String, Object> respTipoNumero = new HashMap<>();
        respTipoNumero.put("tipoDocumento", 1);
        respTipoNumero.put("nroDocumento", "12345678");

        BadRequestException ex = assertThrows(BadRequestException.class, () -> validar(respTipoNumero, campoDoc));
        assertEquals("tipoDocumento debe ser texto", ex.getMessage());
    }

    @Test
    void m09_limitesPayload_profundidadMayorA2_lanzaBadRequestException() throws Exception {
        FormularioCampoEntity campo1 = campo("campo1", TipoCampoEnum.TEXT, false, null, null);

        Map<String, Object> nivel3 = Map.of("profundo", "valor");
        Map<String, Object> nivel2 = Map.of("medio", nivel3);
        Map<String, Object> nivel1 = new HashMap<>();
        nivel1.put("campo1", nivel2);

        BadRequestException ex = assertThrows(BadRequestException.class, () -> validar(nivel1, campo1));
        assertTrue(ex.getMessage().contains("profundidad"));
    }

    @Test
    void m09_limitesPayload_longitudStringMayorA2000_lanzaBadRequestException() throws Exception {
        FormularioCampoEntity campo1 = campo("campo1", TipoCampoEnum.TEXT, false, null, null);

        Map<String, Object> respLarga = new HashMap<>();
        respLarga.put("campo1", "a".repeat(2001));

        BadRequestException ex = assertThrows(BadRequestException.class, () -> validar(respLarga, campo1));
        assertTrue(ex.getMessage().contains("longitud máxima"));
    }

    @Test
    void m09_limitesPayload_cantidadCamposMayorA100_lanzaBadRequestException() throws Exception {
        Map<String, Object> muchasRespuestas = new HashMap<>();
        for (int i = 0; i <= 100; i++) {
            muchasRespuestas.put("campo_" + i, "valor");
        }

        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> ReflectionTestUtils.invokeMethod(service, "validarRespuestasDinamicas", muchasRespuestas));
        assertTrue(ex.getMessage().contains("excede el límite permitido"));
    }
}
