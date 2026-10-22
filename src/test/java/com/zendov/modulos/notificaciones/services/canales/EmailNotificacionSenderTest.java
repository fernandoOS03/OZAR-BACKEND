package com.zendov.modulos.notificaciones.services.canales;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.zendov.modulos.notificaciones.model.MensajeNotificacion;
import com.zendov.shared.enums.CanalNotificacionEnum;

import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.ses.model.SendEmailRequest;
import software.amazon.awssdk.services.ses.model.SendRawEmailRequest;

@ExtendWith(MockitoExtension.class)
class EmailNotificacionSenderTest {

    @Mock
    private SesClient sesClient;

    private EmailNotificacionSender sender;

    @BeforeEach
    void setUp() {
        sender = new EmailNotificacionSender(sesClient, "soporte@zendov.com");
    }

    @Test
    void testGetCanal() {
        assertEquals(CanalNotificacionEnum.EMAIL, sender.getCanal());
    }

    @Test
    void testEnvioSimpleSinAdjunto() {
        MensajeNotificacion mensaje = new MensajeNotificacion(
                CanalNotificacionEnum.EMAIL,
                "carlos@example.com",
                "Bienvenido Carlos",
                "<p>Hola Carlos</p>",
                null
        );

        sender.enviar(mensaje);

        ArgumentCaptor<SendEmailRequest> captor = ArgumentCaptor.forClass(SendEmailRequest.class);
        verify(sesClient).sendEmail(captor.capture());
        verify(sesClient, never()).sendRawEmail(any(SendRawEmailRequest.class));

        SendEmailRequest request = captor.getValue();
        assertEquals("soporte@zendov.com", request.source());
        assertEquals("carlos@example.com", request.destination().toAddresses().get(0));
        assertEquals("Bienvenido Carlos", request.message().subject().data());
        assertEquals("<p>Hola Carlos</p>", request.message().body().html().data());
    }

    @Test
    void testEnvioConAdjuntoPdf() {
        byte[] pdfContent = "%PDF-1.4 dummy content".getBytes();
        MensajeNotificacion.ArchivoAdjunto adjunto = new MensajeNotificacion.ArchivoAdjunto(
                "boleto-123.pdf",
                pdfContent,
                "application/pdf"
        );

        MensajeNotificacion mensaje = new MensajeNotificacion(
                CanalNotificacionEnum.EMAIL,
                "carlos@example.com",
                "Tu Boleto Digital",
                "<p>Adjunto encontrarás tu boleto</p>",
                adjunto
        );

        sender.enviar(mensaje);

        ArgumentCaptor<SendRawEmailRequest> captor = ArgumentCaptor.forClass(SendRawEmailRequest.class);
        verify(sesClient).sendRawEmail(captor.capture());
        verify(sesClient, never()).sendEmail(any(SendEmailRequest.class));

        SendRawEmailRequest rawRequest = captor.getValue();
        assertEquals(true, rawRequest.rawMessage().data().asByteArray().length > 0);
    }

    @Test
    void testEnvioDestinatarioInvalidoLanzaExcepcion() {
        MensajeNotificacion mensajeNulo = new MensajeNotificacion(
                CanalNotificacionEnum.EMAIL,
                null,
                "Asunto",
                "Cuerpo",
                null
        );

        assertThrows(IllegalArgumentException.class, () -> sender.enviar(mensajeNulo));

        MensajeNotificacion mensajeEnBlanco = new MensajeNotificacion(
                CanalNotificacionEnum.EMAIL,
                "   ",
                "Asunto",
                "Cuerpo",
                null
        );

        assertThrows(IllegalArgumentException.class, () -> sender.enviar(mensajeEnBlanco));
    }
}
