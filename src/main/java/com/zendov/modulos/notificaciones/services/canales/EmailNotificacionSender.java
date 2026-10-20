package com.zendov.modulos.notificaciones.services.canales;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Properties;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.zendov.modulos.notificaciones.model.MensajeNotificacion;
import com.zendov.shared.enums.CanalNotificacionEnum;
import com.zendov.shared.utils.LogMasker;

import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.ses.model.Body;
import software.amazon.awssdk.services.ses.model.Content;
import software.amazon.awssdk.services.ses.model.Destination;
import software.amazon.awssdk.services.ses.model.RawMessage;
import software.amazon.awssdk.services.ses.model.SendEmailRequest;
import software.amazon.awssdk.services.ses.model.SendRawEmailRequest;

@Slf4j
@Component
public class EmailNotificacionSender implements NotificacionCanalSender {

    private final SesClient sesClient;

    @Value("${aws.ses.sender-email:soporte@zendov.com}")
    private String remitente;

    @Autowired
    public EmailNotificacionSender(SesClient sesClient) {
        this.sesClient = sesClient;
    }

    public EmailNotificacionSender(SesClient sesClient, String remitente) {
        this.sesClient = sesClient;
        this.remitente = remitente;
    }

    @Override
    public CanalNotificacionEnum getCanal() {
        return CanalNotificacionEnum.EMAIL;
    }

    @Override
    public void enviar(MensajeNotificacion mensaje) {
        if (mensaje == null || mensaje.destinatario() == null || mensaje.destinatario().trim().isBlank()) {
            log.warn("[Email] Destinatario no provisto o en blanco. Envío cancelado.");
            throw new IllegalArgumentException("El destinatario no puede ser nulo o vacío");
        }

        String destino = mensaje.destinatario().trim();
        String maskedEmail = LogMasker.maskEmail(destino);

        if (mensaje.adjunto() == null) {
            enviarSimple(destino, mensaje.asunto(), mensaje.cuerpoHtml(), maskedEmail);
        } else {
            enviarConAdjunto(destino, mensaje.asunto(), mensaje.cuerpoHtml(), mensaje.adjunto(), maskedEmail);
        }
    }

    private void enviarSimple(String destino, String asunto, String cuerpoHtml, String maskedEmail) {
        try {
            Destination destination = Destination.builder().toAddresses(destino).build();
            Content contentSubject = Content.builder().data(asunto != null ? asunto : "").charset("UTF-8").build();
            Content contentBody = Content.builder().data(cuerpoHtml != null ? cuerpoHtml : "").charset("UTF-8").build();

            software.amazon.awssdk.services.ses.model.Message message = software.amazon.awssdk.services.ses.model.Message.builder()
                    .subject(contentSubject)
                    .body(Body.builder().html(contentBody).build())
                    .build();

            SendEmailRequest request = SendEmailRequest.builder()
                    .source(remitente)
                    .destination(destination)
                    .message(message)
                    .build();

            sesClient.sendEmail(request);
            log.info("[Email] Correo simple enviado exitosamente a {}", maskedEmail);
        } catch (Exception e) {
            log.error("[Email] Error al enviar correo simple a {}: {}", maskedEmail, e.getMessage(), e);
            throw new RuntimeException("Error al enviar email a " + maskedEmail + ": " + e.getMessage(), e);
        }
    }

    private void enviarConAdjunto(String destino, String asunto, String cuerpoHtml,
            MensajeNotificacion.ArchivoAdjunto adjunto, String maskedEmail) {
        try {
            Session session = Session.getInstance(new Properties());
            MimeMessage mimeMessage = new MimeMessage(session);

            mimeMessage.setFrom(new InternetAddress(remitente));
            mimeMessage.setRecipient(Message.RecipientType.TO, new InternetAddress(destino));
            mimeMessage.setSubject(asunto != null ? asunto : "", "UTF-8");

            MimeBodyPart htmlPart = new MimeBodyPart();
            htmlPart.setContent(cuerpoHtml != null ? cuerpoHtml : "", "text/html; charset=UTF-8");

            MimeBodyPart pdfPart = new MimeBodyPart();
            String nombreArchivo = (adjunto.nombreArchivo() != null && !adjunto.nombreArchivo().isBlank())
                    ? adjunto.nombreArchivo()
                    : "boleto.pdf";
            pdfPart.setFileName(nombreArchivo);
            String mimeType = (adjunto.mimeType() != null && !adjunto.mimeType().isBlank())
                    ? adjunto.mimeType()
                    : "application/pdf";
            pdfPart.setContent(adjunto.contenido(), mimeType);
            pdfPart.setHeader("Content-Transfer-Encoding", "base64");

            MimeMultipart multipart = new MimeMultipart("mixed");
            multipart.addBodyPart(htmlPart);
            multipart.addBodyPart(pdfPart);
            mimeMessage.setContent(multipart);

            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            mimeMessage.writeTo(outputStream);
            byte[] rawMessageBytes = outputStream.toByteArray();

            RawMessage rawMessage = RawMessage.builder()
                    .data(SdkBytes.fromByteArray(rawMessageBytes))
                    .build();

            SendRawEmailRequest rawRequest = SendRawEmailRequest.builder()
                    .rawMessage(rawMessage)
                    .build();

            sesClient.sendRawEmail(rawRequest);
            log.info("[Email] Correo con adjunto '{}' enviado exitosamente a {}", nombreArchivo, maskedEmail);
        } catch (MessagingException | IOException e) {
            log.error("[Email] Error al construir/enviar correo con adjunto para {}: {}", maskedEmail, e.getMessage(), e);
            throw new RuntimeException("Error al enviar email con adjunto a " + maskedEmail + ": " + e.getMessage(), e);
        }
    }
}
