package com.zendov.eventos.modulos.boletos.services;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.zendov.eventos.core.multitenancy.TenantContext;
import com.zendov.eventos.modulos.eventos.entities.EventoEntity;
import com.zendov.eventos.modulos.eventos.repositories.EventoRepository;
import com.zendov.eventos.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.eventos.modulos.participantes.repositories.ParticipantRepository;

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
                qrGeneratorService
        );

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
}
