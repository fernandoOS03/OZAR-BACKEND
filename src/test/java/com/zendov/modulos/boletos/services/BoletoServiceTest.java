package com.zendov.modulos.boletos.services;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ModuleDisabledException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.services.QrGeneratorService;

class BoletoServiceTest {

    private BoletoService boletoService;
    private ParticipantRepository participantRepository;
    private EventoRepository eventoRepository;
    private QrGeneratorService qrGeneratorService;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        participantRepository = mock(ParticipantRepository.class);
        eventoRepository = mock(EventoRepository.class);
        qrGeneratorService = new QrGeneratorService();
        objectMapper = new ObjectMapper();

        boletoService = new BoletoService(
                participantRepository,
                eventoRepository,
                qrGeneratorService);

        TenantContext.clear();
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("Debe generar PDF de boleto válido con Thymeleaf y OpenHtmlToPdf con fallback limpio sin imágenes")
    void generarPdfParticipante_exitoso() {
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(UUID.randomUUID());

        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("nombres", "Carlos Alberto");
        respuestas.put("apellidos", "Mendoza Díaz");
        respuestas.put("nroDocumento", "73849102");
        respuestas.put("tipoDocumento", "DNI");
        respuestas.put("pais", "Perú");
        respuestas.put("sede", "LIMA_CENTRO");
        respuestas.put("rol", "PARTICIPANTE");
        participante.setRespuestasDinamicas(respuestas);

        byte[] pdfBytes = boletoService.generarPdfParticipante(participante);

        assertNotNull(pdfBytes);
        assertTrue(pdfBytes.length > 1000, "El PDF generado debe contener bytes válidos");

        // Validar cabecera PDF (%PDF-)
        String header = new String(pdfBytes, 0, Math.min(pdfBytes.length, 5));
        assertTrue(header.startsWith("%PDF"), "El archivo generado debe tener firma de PDF válida");
    }

    @Test
    @DisplayName("Debe generar PDF incluso con respuestas incompletas o campos nulos en el participante")
    void generarPdfParticipante_conCamposNulos() {
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(UUID.randomUUID());

        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("nombres", "Ana");
        // apellidos omitted
        respuestas.put("nroDocumento", "00112233");
        participante.setRespuestasDinamicas(respuestas);

        byte[] pdfBytes = boletoService.generarPdfParticipante(participante);

        assertNotNull(pdfBytes);
        assertTrue(pdfBytes.length > 1000);

        String header = new String(pdfBytes, 0, Math.min(pdfBytes.length, 5));
        assertTrue(header.startsWith("%PDF"));
    }

    @Test
    @DisplayName("Debe generar PDF integrando configuración visual dinámica (Cloudflare R2 / formConfig) del evento")
    void generarPdfParticipante_conConfiguracionVisualDinamica() {
        String tenant = "evt_congreso_dinamico";
        TenantContext.setCurrentTenant(tenant);

        EventoEntity evento = new EventoEntity();
        evento.setId(UUID.randomUUID());
        evento.setTenantId(tenant);
        evento.setNombre("Congreso Dinámico Cloudflare R2");
        evento.setRequiereBoletos(true);

        ObjectNode formConfig = objectMapper.createObjectNode();
        formConfig.put("logoUrl", "https://pub-r2.example.com/logos/evento-logo.png");
        formConfig.put("fondoUrl", "https://pub-r2.example.com/fondos/evento-fondo.png");
        evento.setFormConfig(formConfig);

        when(eventoRepository.findByTenantId(tenant)).thenReturn(Optional.of(evento));

        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(UUID.randomUUID());
        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("nombres", "Lucía");
        respuestas.put("apellidos", "Vega");
        respuestas.put("nroDocumento", "87654321");
        participante.setRespuestasDinamicas(respuestas);

        byte[] pdfBytes = boletoService.generarPdfParticipante(participante);

        assertNotNull(pdfBytes);
        assertTrue(pdfBytes.length > 1000);

        String header = new String(pdfBytes, 0, Math.min(pdfBytes.length, 5));
        assertTrue(header.startsWith("%PDF"));
    }

    @Test
    @DisplayName("A-02: BoletoService no tiene @Transactional en clase ni métodos y delega a BoletoQueryService con una sola lectura de evento")
    void boletoService_noTransactionalYUnaSolaConsultaEvento() throws NoSuchMethodException {
        assertFalse(BoletoService.class.isAnnotationPresent(Transactional.class));
        for (Method m : BoletoService.class.getDeclaredMethods()) {
            assertFalse(m.isAnnotationPresent(Transactional.class),
                    "BoletoService." + m.getName() + " no debe tener @Transactional");
        }
        assertTrue(BoletoQueryService.class.getMethod("cargarBoletoParaEmision", UUID.class)
                .isAnnotationPresent(Transactional.class));
        assertTrue(BoletoQueryService.class.getMethod("cargarBoletoParaPreview", UUID.class)
                .isAnnotationPresent(Transactional.class));

        String tenant = "evt_boletos_tx";
        TenantContext.setCurrentTenant(tenant);
        UUID participanteId = UUID.randomUUID();

        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(participanteId);
        participante.setEstadoGeneral(EstadoGeneralEnum.CONFIRMADO);
        participante.setRespuestasDinamicas(Map.of("nombres", "Elena", "apellidos", "Ríos", "nroDocumento", "44556677"));

        EventoEntity evento = new EventoEntity();
        evento.setId(UUID.randomUUID());
        evento.setTenantId(tenant);
        evento.setNombre("Evento Boletos");
        evento.setRequiereBoletos(true);

        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(eventoRepository.findByTenantId(tenant)).thenReturn(Optional.of(evento));

        byte[] pdf = boletoService.enviarBoletoIndividual(participanteId);
        assertNotNull(pdf);
        assertTrue(new String(pdf, 0, Math.min(pdf.length, 5)).startsWith("%PDF"));
        verify(eventoRepository, times(1)).findByTenantId(tenant);
    }

    @Test
    @DisplayName("A-02 / A-07: enviarBoletoIndividual lanza BadRequestException si no está confirmado, ModuleDisabledException si módulo inactivo y ResourceNotFoundException si no existe")
    void enviarBoletoIndividual_validaReglasDominio() {
        String tenant = "evt_boletos_rules";
        TenantContext.setCurrentTenant(tenant);
        UUID missingId = UUID.randomUUID();
        when(participantRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> boletoService.enviarBoletoIndividual(missingId));

        UUID inscritoId = UUID.randomUUID();
        ParticipantsEntity inscrito = new ParticipantsEntity();
        inscrito.setId(inscritoId);
        inscrito.setEstadoGeneral(EstadoGeneralEnum.INSCRITO);
        inscrito.setRespuestasDinamicas(Map.of("nroDocumento", "12345678"));

        EventoEntity eventoActivo = new EventoEntity();
        eventoActivo.setTenantId(tenant);
        eventoActivo.setRequiereBoletos(true);

        when(participantRepository.findById(inscritoId)).thenReturn(Optional.of(inscrito));
        when(eventoRepository.findByTenantId(tenant)).thenReturn(Optional.of(eventoActivo));
        assertThrows(BadRequestException.class, () -> boletoService.enviarBoletoIndividual(inscritoId));

        eventoActivo.setRequiereBoletos(false);
        assertThrows(ModuleDisabledException.class, () -> boletoService.enviarBoletoIndividual(inscritoId));
    }
}
