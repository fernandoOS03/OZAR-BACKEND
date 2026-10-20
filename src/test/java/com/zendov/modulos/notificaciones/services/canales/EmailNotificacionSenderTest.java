package com.zendov.modulos.notificaciones.services.canales;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.zendov.modulos.boletos.services.BoletoService;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.notificaciones.entities.PlantillaNotificacionEntity;
import com.zendov.modulos.notificaciones.model.NotificacionContexto;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.shared.enums.CanalNotificacionEnum;
import com.zendov.shared.enums.TipoDisparadorEnum;
import com.zendov.modulos.notificaciones.services.EmailService;
import com.zendov.modulos.notificaciones.services.EmailWithAttachmentService;

@ExtendWith(MockitoExtension.class)
class EmailNotificacionSenderTest {

        @Mock
        private EmailService emailService;

        @Mock
        private EmailWithAttachmentService emailWithAttachmentService;

        @Mock
        private BoletoService boletoService;

        @InjectMocks
        private EmailNotificacionSender sender;

        private ParticipantsEntity participante;
        private EventoEntity evento;

        @BeforeEach
        void setUp() {
                participante = new ParticipantsEntity();
                participante.setId(UUID.randomUUID());
                Map<String, Object> respuestas = new HashMap<>();
                respuestas.put("email", "test@zendov.com");
                respuestas.put("nombres", "Carlos");
                participante.setRespuestasDinamicas(respuestas);

                evento = new EventoEntity();
                evento.setId(UUID.randomUUID());
                evento.setNombre("Retiro Anual");
                evento.setRequiereBoletos(true);
        }

        @Test
        void testEnvioEstandarSinBoletoAdjunto() {
                PlantillaNotificacionEntity plantilla = PlantillaNotificacionEntity.builder()
                                .tipoDisparador(TipoDisparadorEnum.REGISTRO_INICIAL)
                                .canalNotificacion(CanalNotificacionEnum.EMAIL)
                                .activa(true)
                                .asunto("Bienvenido {{nombre_participante}}")
                                .cuerpo("<p>Hola {{nombre_participante}}</p>")
                                .adjuntarBoleto(false)
                                .build();

                Map<String, String> vars = Map.of("nombre_participante", "Carlos");

                NotificacionContexto contexto = NotificacionContexto.builder()
                                .participante(participante)
                                .evento(evento)
                                .tipoDisparador(TipoDisparadorEnum.REGISTRO_INICIAL)
                                .plantilla(plantilla)
                                .variables(vars)
                                .build();

                sender.enviar(contexto);

                verify(emailService).sendEmail(eq("test@zendov.com"), eq("Bienvenido Carlos"), contains("Hola Carlos"));
                verify(emailWithAttachmentService, never()).sendEmailWithPdf(anyString(), anyString(), anyString(),
                                any(), anyString());
        }

        @Test
        void testEnvioConBoletoAdjunto() {
                PlantillaNotificacionEntity plantilla = PlantillaNotificacionEntity.builder()
                                .tipoDisparador(TipoDisparadorEnum.ENTREGA_BOLETO)
                                .canalNotificacion(CanalNotificacionEnum.EMAIL)
                                .activa(true)
                                .asunto("Tu Boleto Digital")
                                .cuerpo("<p>Adjuntamos tu boleto</p>")
                                .adjuntarBoleto(true)
                                .build();

                byte[] fakePdf = "PDF_CONTENT".getBytes();
                when(boletoService.generarPdfParticipante(participante.getId())).thenReturn(fakePdf);

                NotificacionContexto contexto = NotificacionContexto.builder()
                                .participante(participante)
                                .evento(evento)
                                .tipoDisparador(TipoDisparadorEnum.ENTREGA_BOLETO)
                                .plantilla(plantilla)
                                .variables(Map.of())
                                .build();

                sender.enviar(contexto);

                verify(boletoService).generarPdfParticipante(participante.getId());
                verify(emailWithAttachmentService).sendEmailWithPdf(
                                eq("test@zendov.com"),
                                eq("Tu Boleto Digital"),
                                contains("Adjuntamos tu boleto"),
                                eq(fakePdf),
                                anyString());
                verify(emailService, never()).sendEmail(anyString(), anyString(), anyString());
        }
}
