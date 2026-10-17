package com.goodNews.genesis.modulos.notificaciones.services.canales;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.goodNews.genesis.modulos.notificaciones.entities.PlantillaNotificacionEntity;
import com.goodNews.genesis.modulos.notificaciones.model.NotificacionContexto;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.shared.enums.CanalNotificacionEnum;
import com.goodNews.genesis.shared.enums.TipoDisparadorEnum;

class WhatsAppNotificacionSenderTest {

    private WhatsAppNotificacionSender sender;

    @BeforeEach
    void setUp() {
        sender = new WhatsAppNotificacionSender();
    }

    @Test
    void testGetCanal() {
        assertEquals(CanalNotificacionEnum.WHATSAPP, sender.getCanal());
    }

    @Test
    void testEnsamblarTextoWhatsAppLimpiaHtmlYReemplazaVariables() {
        PlantillaNotificacionEntity plantilla = PlantillaNotificacionEntity.builder()
                .tipoDisparador(TipoDisparadorEnum.REGISTRO_INICIAL)
                .canalNotificacion(CanalNotificacionEnum.WHATSAPP)
                .cuerpo("<p>Hola <b>{{nombre_participante}}</b></p><br/>Bienvenido a {{nombre_evento}}.")
                .incluirResumen(true)
                .incluirPautas(true)
                .textoPautas("Traer ropa cómoda")
                .incluirEnlaceBoleto(true)
                .build();

        Map<String, String> vars = Map.of(
                "nombre_participante", "David",
                "nombre_evento", "Congreso 2026",
                "nro_documento", "77889900",
                "pais", "Colombia",
                "enlace_boleto", "https://ozar.com/boleto/123"
        );

        String ensamblado = sender.ensamblarTextoWhatsApp(plantilla, vars);
        String formateado = sender.reemplazarPlaceholders(ensamblado, vars);

        assertTrue(formateado.contains("*David*"));
        assertTrue(formateado.contains("Bienvenido a Congreso 2026"));
        assertTrue(formateado.contains("Resumen de registro:"));
        assertTrue(formateado.contains("Pautas de asistencia:"));
        assertTrue(formateado.contains("Tu Boleto Digital"));
        assertTrue(formateado.contains("https://ozar.com/boleto/123"));
        assertFalse(formateado.contains("<p>"));
        assertFalse(formateado.contains("<b>"));
    }

    @Test
    void testEnviarSinTelefonoNoLanzaExcepcion() {
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(UUID.randomUUID());
        // Sin teléfono

        PlantillaNotificacionEntity plantilla = PlantillaNotificacionEntity.builder()
                .tipoDisparador(TipoDisparadorEnum.REGISTRO_INICIAL)
                .cuerpo("Mensaje")
                .build();

        NotificacionContexto contexto = NotificacionContexto.builder()
                .participante(participante)
                .tipoDisparador(TipoDisparadorEnum.REGISTRO_INICIAL)
                .plantilla(plantilla)
                .build();

        // Debe procesarse sin lanzar excepción
        sender.enviar(contexto);
    }
}
