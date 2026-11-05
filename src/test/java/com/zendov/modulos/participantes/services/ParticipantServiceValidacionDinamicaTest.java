package com.zendov.modulos.participantes.services;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
        when(formularioCampoRepository.findAllByOrderByOrdenAsc()).thenReturn(List.of(campos));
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
}
