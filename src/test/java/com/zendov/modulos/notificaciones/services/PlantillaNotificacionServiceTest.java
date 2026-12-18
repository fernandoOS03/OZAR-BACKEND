package com.zendov.modulos.notificaciones.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.notificaciones.dtos.PlantillaNotificacionRequestDTO;
import com.zendov.modulos.notificaciones.dtos.PlantillaNotificacionResponseDTO;
import com.zendov.modulos.notificaciones.entities.PlantillaNotificacionEntity;
import com.zendov.modulos.notificaciones.repositories.PlantillaNotificacionRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.shared.enums.CanalNotificacionEnum;
import com.zendov.shared.enums.TipoDisparadorEnum;

@ExtendWith(MockitoExtension.class)
@DisplayName("PlantillaNotificacionService: Sanitización HTML con lista blanca OWASP (M-04)")
class PlantillaNotificacionServiceTest {

    @Mock
    private PlantillaNotificacionRepository repository;

    @Mock
    private NotificacionDispatcherService dispatcherService;

    private PlantillaNotificacionService service;

    @BeforeEach
    void setUp() {
        service = new PlantillaNotificacionService(repository, dispatcherService);
    }

    @Test
    @DisplayName("crear() sanitiza scripts y eventos inline manteniendo placeholders {{nombres}}")
    void testCrearPlantillaConSanitizacion() {
        String xssPayload = "<h1>Bienvenido {{nombres}}</h1><script>alert('xss')</script><img src='https://cdn.zendov.com/logo.png' onerror='alert(1)' />";
        PlantillaNotificacionRequestDTO req = PlantillaNotificacionRequestDTO.builder()
                .tipoDisparador(TipoDisparadorEnum.REGISTRO_INICIAL)
                .canalNotificacion(CanalNotificacionEnum.EMAIL)
                .activa(true)
                .asunto("Bienvenido")
                .cuerpoHtml(xssPayload)
                .adjuntarBoleto(true)
                .build();

        UUID id = UUID.randomUUID();
        when(repository.save(any(PlantillaNotificacionEntity.class))).thenAnswer(inv -> {
            PlantillaNotificacionEntity e = inv.getArgument(0);
            e.setId(id);
            return e;
        });

        PlantillaNotificacionResponseDTO res = service.crear(req);
        assertNotNull(res);
        assertEquals(id, res.getId());
        assertEquals(TipoDisparadorEnum.REGISTRO_INICIAL, res.getTipoDisparador());
        assertEquals(CanalNotificacionEnum.EMAIL, res.getCanalNotificacion());
        assertTrue(res.getAdjuntarBoleto());

        // Script y handler onerror eliminados
        assertFalse(res.getCuerpoHtml().contains("<script"));
        assertFalse(res.getCuerpoHtml().contains("onerror"));
        // Placeholder y estructura HTML seguros preservados
        assertTrue(res.getCuerpoHtml().contains("<h1>Bienvenido {{nombres}}</h1>"));
        assertTrue(res.getCuerpoHtml().contains("src=\"https://cdn.zendov.com/logo.png\""));
    }

    @Test
    @DisplayName("sanitizarCuerpoHtml() neutraliza enlaces con esquema javascript:")
    void testSanitizarCuerpoHtml_EliminaJavascriptEnHref() {
        String payload = "<p><a href=\"javascript:alert('pwned')\">Haz clic aquí</a></p>";
        String sanitized = service.sanitizarCuerpoHtml(payload);

        assertFalse(sanitized.contains("javascript:"));
        assertTrue(sanitized.contains("Haz clic aquí"));
    }

    @Test
    @DisplayName("sanitizarCuerpoHtml() preserva parámetros de consulta legítimos como ?online=1 (evita falso positivo regex)")
    void testSanitizarCuerpoHtml_PreservaParametrosLegitimosEnUrls() {
        String payload = "<a href=\"https://zendov.com/reunion?online=1&amp;user=123\">Unirse a reunión</a>";
        String sanitized = service.sanitizarCuerpoHtml(payload);

        assertTrue(sanitized.contains("online=1") || sanitized.contains("online&#61;1"),
                "El parámetro online=1 debe conservarse y no ser eliminado como un evento inline");
        assertTrue(sanitized.contains("rel=\"nofollow\""), "Los enlaces deben contener rel=nofollow por política OWASP");
    }

    @Test
    @DisplayName("sanitizarCuerpoHtml() bloquea estilos en línea peligrosos con expression(), url(), javascript: o @import")
    void testSanitizarCuerpoHtml_BloqueaStyleInseguro() {
        String payloadExpression = "<div style=\"width: expression(alert(1)); color: red;\">Prueba</div>";
        String sanitizedExpression = service.sanitizarCuerpoHtml(payloadExpression);
        assertFalse(sanitizedExpression.contains("expression"), "La propiedad expression() debe ser neutralizada");

        String payloadUrl = "<div style=\"background-image: url('http://evil.com/leak'); color: blue;\">Prueba</div>";
        String sanitizedUrl = service.sanitizarCuerpoHtml(payloadUrl);
        assertFalse(sanitizedUrl.contains("url("), "La función url() en style debe ser neutralizada");
    }

    @Test
    @DisplayName("sanitizarCuerpoHtml() permite estilos en línea seguros")
    void testSanitizarCuerpoHtml_PermiteStyleSeguro() {
        String payload = "<p style=\"color: #333333; font-size: 14px; text-align: center;\">Texto con formato seguro</p>";
        String sanitized = service.sanitizarCuerpoHtml(payload);

        assertTrue(sanitized.contains("style="));
        assertTrue(sanitized.contains("color:#333333") || sanitized.contains("color: #333333"));
        assertTrue(sanitized.contains("font-size:14px") || sanitized.contains("font-size: 14px"));
    }

    @Test
    @DisplayName("sanitizarCuerpoHtml() elimina tags peligrosos como iframe, object, embed, form, meta, link y style")
    void testSanitizarCuerpoHtml_EliminaTagsPeligrosos() {
        String payload = "<div>" +
                "<iframe src=\"https://evil.com\"></iframe>" +
                "<object data=\"payload.swf\"></object>" +
                "<embed src=\"payload.swf\">" +
                "<form action=\"https://evil.com\"><input type=\"text\"/></form>" +
                "<meta http-equiv=\"refresh\" content=\"0;url=http://evil.com\"/>" +
                "<link rel=\"stylesheet\" href=\"http://evil.com/style.css\"/>" +
                "<style>body { display: none; }</style>" +
                "<p>Contenido legítimo</p>" +
                "</div>";

        String sanitized = service.sanitizarCuerpoHtml(payload);

        assertFalse(sanitized.contains("<iframe"));
        assertFalse(sanitized.contains("<object"));
        assertFalse(sanitized.contains("<embed"));
        assertFalse(sanitized.contains("<form"));
        assertFalse(sanitized.contains("<meta"));
        assertFalse(sanitized.contains("<link"));
        assertFalse(sanitized.contains("<style"));
        assertTrue(sanitized.contains("<p>Contenido legítimo</p>"));
    }

    @Test
    @DisplayName("previewConEjemplo() sanitiza contenido preexistente almacenado")
    void testPreviewConEjemplo_SanitizaHtmlAlmacenado() {
        UUID id = UUID.randomUUID();
        PlantillaNotificacionEntity entity = new PlantillaNotificacionEntity();
        entity.setId(id);
        entity.setCuerpo("<h2>Hola {{nombres}}</h2><script>alert('stored-xss')</script><a href=\"javascript:steal()\">Premio</a>");

        when(repository.findById(id)).thenReturn(Optional.of(entity));

        String preview = service.previewConEjemplo(id);

        assertNotNull(preview);
        assertFalse(preview.contains("<script"));
        assertFalse(preview.contains("javascript:"));
        assertTrue(preview.contains("<h2>Hola {{nombres}}</h2>"));
    }

    @Test
    @DisplayName("resolverYEnviar() delega correctamente al dispatcher")
    void testResolverYEnviarDelegaADispatcher() {
        UUID participanteId = UUID.randomUUID();
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(participanteId);

        EventoEntity evento = new EventoEntity();
        evento.setNombre("Conferencia 2026");

        service.resolverYEnviar(TipoDisparadorEnum.CONFIRMACION_FINAL, participante, evento);

        verify(dispatcherService).despacharIndividual(participante, evento, TipoDisparadorEnum.CONFIRMACION_FINAL);
    }
}
