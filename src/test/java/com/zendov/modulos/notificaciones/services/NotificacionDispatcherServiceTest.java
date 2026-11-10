package com.zendov.modulos.notificaciones.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.zendov.core.security.services.EventModuleCapabilityService;
import com.zendov.modulos.boletos.services.BoletoService;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.notificaciones.entities.LogNotificacionEntity;
import com.zendov.modulos.notificaciones.entities.PlantillaNotificacionEntity;
import com.zendov.modulos.notificaciones.enums.EstadoEnvioNotificacionEnum;
import com.zendov.modulos.notificaciones.model.MensajeNotificacion;
import com.zendov.modulos.notificaciones.repositories.LogNotificacionRepository;
import com.zendov.modulos.notificaciones.repositories.PlantillaNotificacionRepository;
import com.zendov.modulos.notificaciones.services.canales.NotificacionCanalSender;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.shared.enums.CanalNotificacionEnum;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.ModuloEnum;
import com.zendov.shared.enums.TipoDisparadorEnum;

@ExtendWith(MockitoExtension.class)
class NotificacionDispatcherServiceTest {

    @Mock
    private PlantillaNotificacionRepository plantillaRepository;

    @Mock
    private ParticipantRepository participantRepository;

    @Mock
    private EventoRepository eventoRepository;

    @Mock
    private EventModuleCapabilityService moduleCapabilityService;

    @Mock
    private BoletoService boletoService;

    @Mock
    private LogNotificacionRepository logNotificacionRepository;

    @Mock
    private NotificacionCanalSender emailSender;

    private NotificacionDispatcherService dispatcherService;

    private EventoEntity evento;
    private ParticipantsEntity participante;
    private UUID eventoId;
    private UUID participanteId;

    @BeforeEach
    void setUp() {
        when(emailSender.getCanal()).thenReturn(CanalNotificacionEnum.EMAIL);

        dispatcherService = new NotificacionDispatcherService(
                plantillaRepository,
                participantRepository,
                eventoRepository,
                moduleCapabilityService,
                boletoService,
                logNotificacionRepository,
                List.of(emailSender),
                "https://frontend.com/viaje",
                "https://frontend.com/boleto"
        );

        eventoId = UUID.randomUUID();
        evento = EventoEntity.builder()
                .id(eventoId)
                .nombre("Retiro Espiritual 2026")
                .tenantId("tenant_retiro")
                .slug("retiro-2026")
                .activo(true)
                .build();

        participanteId = UUID.randomUUID();
        participante = new ParticipantsEntity();
        participante.setId(participanteId);
        participante.setEstadoGeneral(EstadoGeneralEnum.CONFIRMADO);
        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("nombres", "Juan & Maria");
        respuestas.put("apellidos", "Perez <Tag>");
        respuestas.put("email", "juan.perez@example.com");
        respuestas.put("nroDocumento", "76543210");
        participante.setRespuestasDinamicas(respuestas);
    }

    @Test
    @DisplayName("Despacho omitido si el módulo de notificaciones no está habilitado")
    void despachoOmitidoSiModuloDeshabilitado() {
        when(moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.NOTIFICACIONES)).thenReturn(false);
        when(moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.CORREOS)).thenReturn(false);

        dispatcherService.despacharIndividual(participante, evento, TipoDisparadorEnum.REGISTRO_INICIAL);

        verify(plantillaRepository, never()).findByTipoDisparadorAndCanalNotificacion(any(), any());
        verify(emailSender, never()).enviar(any());
    }

    @Test
    @DisplayName("Despacho omitido si no existe plantilla configurada")
    void despachoOmitidoSiNoExistePlantilla() {
        when(moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.NOTIFICACIONES)).thenReturn(true);
        when(plantillaRepository.findByTipoDisparadorAndCanalNotificacion(TipoDisparadorEnum.REGISTRO_INICIAL, CanalNotificacionEnum.EMAIL))
                .thenReturn(Optional.empty());

        dispatcherService.despacharIndividual(participante, evento, TipoDisparadorEnum.REGISTRO_INICIAL);

        verify(emailSender, never()).enviar(any());
    }

    @Test
    @DisplayName("Despacho omitido si la plantilla está inactiva")
    void despachoOmitidoSiPlantillaInactiva() {
        when(moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.NOTIFICACIONES)).thenReturn(true);
        PlantillaNotificacionEntity plantillaInactiva = PlantillaNotificacionEntity.builder()
                .tipoDisparador(TipoDisparadorEnum.REGISTRO_INICIAL)
                .canalNotificacion(CanalNotificacionEnum.EMAIL)
                .activa(false)
                .asunto("Bienvenido")
                .cuerpo("<p>Hola</p>")
                .build();
        when(plantillaRepository.findByTipoDisparadorAndCanalNotificacion(TipoDisparadorEnum.REGISTRO_INICIAL, CanalNotificacionEnum.EMAIL))
                .thenReturn(Optional.of(plantillaInactiva));

        dispatcherService.despacharIndividual(participante, evento, TipoDisparadorEnum.REGISTRO_INICIAL);

        verify(emailSender, never()).enviar(any());
    }

    @Test
    @DisplayName("Idempotencia: Despacho omitido si ya existe log con estado ENVIADO")
    void despachoOmitidoPorIdempotencia() {
        when(moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.NOTIFICACIONES)).thenReturn(true);
        PlantillaNotificacionEntity plantilla = PlantillaNotificacionEntity.builder()
                .tipoDisparador(TipoDisparadorEnum.CONFIRMACION_FINAL)
                .canalNotificacion(CanalNotificacionEnum.EMAIL)
                .activa(true)
                .asunto("Confirmado")
                .cuerpo("<p>Confirmado</p>")
                .build();
        when(plantillaRepository.findByTipoDisparadorAndCanalNotificacion(TipoDisparadorEnum.CONFIRMACION_FINAL, CanalNotificacionEnum.EMAIL))
                .thenReturn(Optional.of(plantilla));
        when(logNotificacionRepository.existsByParticipanteIdAndTipoDisparadorAndCanalAndEstadoEnvio(
                participanteId, TipoDisparadorEnum.CONFIRMACION_FINAL, CanalNotificacionEnum.EMAIL, EstadoEnvioNotificacionEnum.ENVIADO))
                .thenReturn(true);

        dispatcherService.despacharIndividual(participante, evento, TipoDisparadorEnum.CONFIRMACION_FINAL);

        verify(emailSender, never()).enviar(any());
    }

    @Test
    @DisplayName("Despacho exitoso: escapa variables con HtmlUtils y actualiza log a ENVIADO")
    void despachoExitosoSimple() {
        when(moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.NOTIFICACIONES)).thenReturn(true);

        PlantillaNotificacionEntity plantilla = PlantillaNotificacionEntity.builder()
                .tipoDisparador(TipoDisparadorEnum.REGISTRO_INICIAL)
                .canalNotificacion(CanalNotificacionEnum.EMAIL)
                .activa(true)
                .asunto("Hola {{nombres}}")
                .cuerpo("<p>Estimado {{nombres}} {{apellidos}}, bienvenido a {{nombre_evento}}.</p>")
                .adjuntarBoleto(false)
                .incluirEnlaceBoleto(false)
                .build();
        when(plantillaRepository.findByTipoDisparadorAndCanalNotificacion(TipoDisparadorEnum.REGISTRO_INICIAL, CanalNotificacionEnum.EMAIL))
                .thenReturn(Optional.of(plantilla));

        when(logNotificacionRepository.existsByParticipanteIdAndTipoDisparadorAndCanalAndEstadoEnvio(
                participanteId, TipoDisparadorEnum.REGISTRO_INICIAL, CanalNotificacionEnum.EMAIL, EstadoEnvioNotificacionEnum.ENVIADO))
                .thenReturn(false);

        when(logNotificacionRepository.findByParticipanteIdAndTipoDisparadorAndCanal(
                participanteId, TipoDisparadorEnum.REGISTRO_INICIAL, CanalNotificacionEnum.EMAIL))
                .thenReturn(Optional.empty());

        when(logNotificacionRepository.save(any(LogNotificacionEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        dispatcherService.despacharIndividual(participante, evento, TipoDisparadorEnum.REGISTRO_INICIAL);

        ArgumentCaptor<MensajeNotificacion> mensajeCaptor = ArgumentCaptor.forClass(MensajeNotificacion.class);
        verify(emailSender).enviar(mensajeCaptor.capture());

        MensajeNotificacion mensaje = mensajeCaptor.getValue();
        assertEquals(CanalNotificacionEnum.EMAIL, mensaje.canal());
        assertEquals("juan.perez@example.com", mensaje.destinatario());
        // Verificamos que se escapó con HtmlUtils ("&" -> "&amp;", "<" -> "&lt;", ">" -> "&gt;")
        assertEquals("Hola Juan &amp; Maria", mensaje.asunto());
        assertEquals("<p>Estimado Juan &amp; Maria Perez &lt;Tag&gt;, bienvenido a Retiro Espiritual 2026.</p>", mensaje.cuerpoHtml());
        assertNull(mensaje.adjunto());

        ArgumentCaptor<LogNotificacionEntity> logCaptor = ArgumentCaptor.forClass(LogNotificacionEntity.class);
        verify(logNotificacionRepository, org.mockito.Mockito.atLeast(2)).save(logCaptor.capture());
        LogNotificacionEntity finalLog = logCaptor.getAllValues().get(logCaptor.getAllValues().size() - 1);
        assertEquals(EstadoEnvioNotificacionEnum.ENVIADO, finalLog.getEstadoEnvio());
        assertNotNull(finalLog.getSentAt());
        assertNull(finalLog.getErrorDetalle());
    }

    @Test
    @DisplayName("Despacho con boleto adjunto cuando se requiere boleto")
    void despachoConBoletoAdjunto() {
        evento.setRequiereBoletos(false);
        when(moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.NOTIFICACIONES)).thenReturn(true);
        when(moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.BOLETOS)).thenReturn(true);
        when(moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.VIAJES)).thenReturn(true);

        PlantillaNotificacionEntity plantilla = PlantillaNotificacionEntity.builder()
                .tipoDisparador(TipoDisparadorEnum.CONFIRMACION_FINAL)
                .canalNotificacion(CanalNotificacionEnum.EMAIL)
                .activa(true)
                .asunto("Confirmado")
                .cuerpo("<p>Tu asistencia está confirmada</p>")
                .adjuntarBoleto(true)
                .build();
        when(plantillaRepository.findByTipoDisparadorAndCanalNotificacion(TipoDisparadorEnum.CONFIRMACION_FINAL, CanalNotificacionEnum.EMAIL))
                .thenReturn(Optional.of(plantilla));

        when(logNotificacionRepository.existsByParticipanteIdAndTipoDisparadorAndCanalAndEstadoEnvio(any(), any(), any(), any()))
                .thenReturn(false);
        when(logNotificacionRepository.findByParticipanteIdAndTipoDisparadorAndCanal(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(logNotificacionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        byte[] fakePdf = "%PDF-1.4 Fake Boleto".getBytes();
        when(boletoService.generarPdfParticipante(participanteId)).thenReturn(fakePdf);

        dispatcherService.despacharIndividual(participante, evento, TipoDisparadorEnum.CONFIRMACION_FINAL);

        ArgumentCaptor<MensajeNotificacion> captor = ArgumentCaptor.forClass(MensajeNotificacion.class);
        verify(emailSender).enviar(captor.capture());

        MensajeNotificacion msg = captor.getValue();
        assertNotNull(msg.adjunto());
        assertEquals("boleto-76543210.pdf", msg.adjunto().nombreArchivo());
        assertEquals("application/pdf", msg.adjunto().mimeType());
        assertEquals(fakePdf, msg.adjunto().contenido());
    }

    @Test
    @DisplayName("Despacho con fallo en sender: log queda en FALLIDO y no relanza excepción")
    void despachoFalloEnSenderNoRelanzaYActualizaLogAFallido() {
        when(moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.NOTIFICACIONES)).thenReturn(true);

        PlantillaNotificacionEntity plantilla = PlantillaNotificacionEntity.builder()
                .tipoDisparador(TipoDisparadorEnum.REGISTRO_INICIAL)
                .canalNotificacion(CanalNotificacionEnum.EMAIL)
                .activa(true)
                .asunto("Bienvenido")
                .cuerpo("<p>Hola</p>")
                .build();
        when(plantillaRepository.findByTipoDisparadorAndCanalNotificacion(TipoDisparadorEnum.REGISTRO_INICIAL, CanalNotificacionEnum.EMAIL))
                .thenReturn(Optional.of(plantilla));
        when(logNotificacionRepository.existsByParticipanteIdAndTipoDisparadorAndCanalAndEstadoEnvio(any(), any(), any(), any()))
                .thenReturn(false);
        when(logNotificacionRepository.findByParticipanteIdAndTipoDisparadorAndCanal(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(logNotificacionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        doThrow(new RuntimeException("SES Service Unavailable")).when(emailSender).enviar(any());

        // Debe ejecutarse sin lanzar excepción
        dispatcherService.despacharIndividual(participante, evento, TipoDisparadorEnum.REGISTRO_INICIAL);

        ArgumentCaptor<LogNotificacionEntity> logCaptor = ArgumentCaptor.forClass(LogNotificacionEntity.class);
        verify(logNotificacionRepository, org.mockito.Mockito.atLeast(2)).save(logCaptor.capture());
        LogNotificacionEntity finalLog = logCaptor.getAllValues().get(logCaptor.getAllValues().size() - 1);

        assertEquals(EstadoEnvioNotificacionEnum.FALLIDO, finalLog.getEstadoEnvio());
        assertEquals("SES Service Unavailable", finalLog.getErrorDetalle());
    }

    @Test
    @DisplayName("Despacho individual a participantes envía correos correctamente")
    void despachoIndividualParticipantes() {
        when(moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.NOTIFICACIONES)).thenReturn(true);

        ParticipantsEntity p1 = new ParticipantsEntity();
        p1.setId(UUID.randomUUID());
        p1.setRespuestasDinamicas(Map.of("email", "p1@test.com", "nombres", "P1"));

        ParticipantsEntity p2 = new ParticipantsEntity();
        p2.setId(UUID.randomUUID());
        p2.setRespuestasDinamicas(Map.of("email", "p2@test.com", "nombres", "P2"));

        PlantillaNotificacionEntity plantilla = PlantillaNotificacionEntity.builder()
                .tipoDisparador(TipoDisparadorEnum.CONFIRMACION_FINAL)
                .canalNotificacion(CanalNotificacionEnum.EMAIL)
                .activa(true)
                .asunto("Confirmado")
                .cuerpo("<p>Hola</p>")
                .build();
        when(plantillaRepository.findByTipoDisparadorAndCanalNotificacion(TipoDisparadorEnum.CONFIRMACION_FINAL, CanalNotificacionEnum.EMAIL))
                .thenReturn(Optional.of(plantilla));
        when(logNotificacionRepository.existsByParticipanteIdAndTipoDisparadorAndCanalAndEstadoEnvio(any(), any(), any(), any()))
                .thenReturn(false);
        when(logNotificacionRepository.findByParticipanteIdAndTipoDisparadorAndCanal(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(logNotificacionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        dispatcherService.despacharIndividual(p1, evento, TipoDisparadorEnum.CONFIRMACION_FINAL);
        dispatcherService.despacharIndividual(p2, evento, TipoDisparadorEnum.CONFIRMACION_FINAL);

        verify(emailSender, org.mockito.Mockito.times(2)).enviar(any());
    }
}
