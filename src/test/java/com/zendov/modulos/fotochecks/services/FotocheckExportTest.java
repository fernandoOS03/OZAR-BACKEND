package com.zendov.modulos.fotochecks.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.SafeAssetUrlValidator;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.fotochecks.dtos.FotocheckElementDTO;
import com.zendov.modulos.fotochecks.dtos.FotocheckExportRequestDTO;
import com.zendov.modulos.fotochecks.dtos.FotocheckLayoutDTO;
import com.zendov.modulos.fotochecks.dtos.FotocheckRuleDTO;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.services.QrGeneratorService;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FotocheckExportTest {

    private static final String TENANT = "tenant_test_export";

    @Mock
    private ParticipantRepository participantRepository;

    @Mock
    private EventoRepository eventoRepository;

    private FotocheckService service;
    private Validator validator;
    private UUID eventId;
    private EventoEntity evento;

    @BeforeEach
    void setUp() {
        TenantContext.setCurrentTenant(TENANT);

        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            validator = factory.getValidator();
        }

        service = new FotocheckService(
                participantRepository,
                eventoRepository,
                new SafeAssetUrlValidator("https://pub-r2.example.com"),
                new QrGeneratorService(),
                2,
                30
        );

        eventId = UUID.randomUUID();
        evento = new EventoEntity();
        evento.setId(eventId);
        evento.setTenantId(TENANT);
        evento.setRequiereFotochecks(true);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private FotocheckLayoutDTO createDefaultLayout() {
        return new FotocheckLayoutDTO(8, 2, 4, "A4");
    }

    private FotocheckElementDTO createTextElement(String field) {
        return new FotocheckElementDTO("text", field, "Valor", 0.0, 0.0, 50.0, 10.0, Map.of("font-size", "12px"));
    }

    @Test
    @DisplayName("Límite de 500: Si la consulta con LIMIT 501 devuelve 501 participantes, lanza BadRequestException")
    void testLimite500ExcedidoLanzaBadRequestException() {
        when(eventoRepository.findById(eventId)).thenReturn(Optional.of(evento));

        List<ParticipantsEntity> lista501 = new ArrayList<>();
        for (int i = 0; i < 501; i++) {
            ParticipantsEntity p = new ParticipantsEntity();
            p.setId(UUID.randomUUID());
            p.setEstadoGeneral(EstadoGeneralEnum.COMPLETADO);
            p.setRespuestasDinamicas(Map.of("nombres", "Participante " + i));
            lista501.add(p);
        }

        when(participantRepository.findByEstadoGeneralOrderByCreatedAtAsc(eq(EstadoGeneralEnum.COMPLETADO), any(Pageable.class)))
                .thenReturn(lista501);

        FotocheckExportRequestDTO request = new FotocheckExportRequestDTO(
                createDefaultLayout(),
                List.of(createTextElement("nombres")),
                List.of(),
                Map.of()
        );

        BadRequestException ex = assertThrows(BadRequestException.class, () -> service.generarPdf(eventId, request));
        assertTrue(ex.getMessage().contains("500"), "Debe indicar el límite de 500");

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(participantRepository).findByEstadoGeneralOrderByCreatedAtAsc(eq(EstadoGeneralEnum.COMPLETADO), pageableCaptor.capture());
        assertEquals(501, pageableCaptor.getValue().getPageSize(), "Debe pedir PageSize = 501 para detectar desborde");
    }

    @Test
    @DisplayName("Límite de 500: Si la consulta devuelve exactamente 500 participantes, procesa exitosamente")
    void testLimite500ExactoProcesaExitosamente() {
        when(eventoRepository.findById(eventId)).thenReturn(Optional.of(evento));

        List<ParticipantsEntity> lista500 = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            ParticipantsEntity p = new ParticipantsEntity();
            p.setId(UUID.randomUUID());
            p.setEstadoGeneral(EstadoGeneralEnum.COMPLETADO);
            p.setRespuestasDinamicas(Map.of("nombres", "Participante " + i));
            lista500.add(p);
        }

        when(participantRepository.findByEstadoGeneralOrderByCreatedAtAsc(eq(EstadoGeneralEnum.COMPLETADO), any(Pageable.class)))
                .thenReturn(lista500);

        FotocheckExportRequestDTO request = new FotocheckExportRequestDTO(
                createDefaultLayout(),
                List.of(createTextElement("nombres")),
                List.of(),
                Map.of()
        );

        byte[] pdf = service.generarPdf(eventId, request);
        assertNotNull(pdf);
        assertTrue(pdf.length > 0);
    }

    @Test
    @DisplayName("Filtro por grupoId: Llama a findByEstadoGeneralAndGrupoIdInOrderByCreatedAtAsc con el grupo específico")
    void testFiltroPorGrupoId() {
        when(eventoRepository.findById(eventId)).thenReturn(Optional.of(evento));

        UUID targetGrupoId = UUID.randomUUID();
        when(participantRepository.findByEstadoGeneralAndGrupoIdInOrderByCreatedAtAsc(
                eq(EstadoGeneralEnum.COMPLETADO),
                eq(List.of(targetGrupoId)),
                any(Pageable.class)
        )).thenReturn(Collections.emptyList());

        FotocheckExportRequestDTO request = new FotocheckExportRequestDTO(
                createDefaultLayout(),
                List.of(createTextElement("nombres")),
                List.of(),
                Map.of(),
                null,
                targetGrupoId,
                0,
                100
        );

        byte[] pdf = service.generarPdf(eventId, request);
        assertNotNull(pdf);

        verify(participantRepository).findByEstadoGeneralAndGrupoIdInOrderByCreatedAtAsc(
                eq(EstadoGeneralEnum.COMPLETADO),
                eq(List.of(targetGrupoId)),
                eq(PageRequest.of(0, 100))
        );
        verify(participantRepository, never()).findByEstadoGeneralOrderByCreatedAtAsc(any(), any());
    }

    @Test
    @DisplayName("Filtro por múltiples grupoIds: Llama a findByEstadoGeneralAndGrupoIdInOrderByCreatedAtAsc")
    void testFiltroPorMultiplesGrupoIds() {
        when(eventoRepository.findById(eventId)).thenReturn(Optional.of(evento));

        UUID g1 = UUID.randomUUID();
        UUID g2 = UUID.randomUUID();
        List<UUID> grupos = List.of(g1, g2);

        when(participantRepository.findByEstadoGeneralAndGrupoIdInOrderByCreatedAtAsc(
                eq(EstadoGeneralEnum.COMPLETADO),
                eq(grupos),
                any(Pageable.class)
        )).thenReturn(Collections.emptyList());

        FotocheckExportRequestDTO request = new FotocheckExportRequestDTO(
                createDefaultLayout(),
                List.of(createTextElement("nombres")),
                List.of(),
                Map.of(),
                grupos,
                null,
                1,
                50
        );

        byte[] pdf = service.generarPdf(eventId, request);
        assertNotNull(pdf);

        verify(participantRepository).findByEstadoGeneralAndGrupoIdInOrderByCreatedAtAsc(
                eq(EstadoGeneralEnum.COMPLETADO),
                eq(grupos),
                eq(PageRequest.of(1, 50))
        );
    }

    @Test
    @DisplayName("Bean Validation: FotocheckExportRequestDTO rechaza elementos > 50")
    void testValidacionElementosMax50() {
        List<FotocheckElementDTO> muchosElementos = new ArrayList<>();
        for (int i = 0; i < 51; i++) {
            muchosElementos.add(createTextElement("campo" + i));
        }

        FotocheckExportRequestDTO dto = new FotocheckExportRequestDTO(
                createDefaultLayout(),
                muchosElementos,
                List.of(),
                Map.of()
        );

        Set<ConstraintViolation<FotocheckExportRequestDTO>> violations = validator.validate(dto);
        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("elements")));
    }

    @Test
    @DisplayName("Bean Validation: FotocheckExportRequestDTO rechaza rules > 50")
    void testValidacionRulesMax50() {
        List<FotocheckRuleDTO> muchasRules = new ArrayList<>();
        for (int i = 0; i < 51; i++) {
            muchasRules.add(new FotocheckRuleDTO("[campo] == 'x' ENTONCES [target] = 'y'", "campo", "==", "x", "target", "y"));
        }

        FotocheckExportRequestDTO dto = new FotocheckExportRequestDTO(
                createDefaultLayout(),
                List.of(createTextElement("campo")),
                muchasRules,
                Map.of()
        );

        Set<ConstraintViolation<FotocheckExportRequestDTO>> violations = validator.validate(dto);
        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("rules")));
    }

    @Test
    @DisplayName("Bean Validation: FotocheckExportRequestDTO rechaza cardStyle > 30 propiedades")
    void testValidacionCardStyleMax30() {
        Map<String, String> style = new HashMap<>();
        for (int i = 0; i < 31; i++) {
            style.put("key" + i, "val" + i);
        }

        FotocheckExportRequestDTO dto = new FotocheckExportRequestDTO(
                createDefaultLayout(),
                List.of(createTextElement("campo")),
                List.of(),
                style
        );

        Set<ConstraintViolation<FotocheckExportRequestDTO>> violations = validator.validate(dto);
        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("cardStyle")));
    }

    @Test
    @DisplayName("Bean Validation: FotocheckElementDTO rechaza style > 30 propiedades")
    void testValidacionElementStyleMax30() {
        Map<String, String> style = new HashMap<>();
        for (int i = 0; i < 31; i++) {
            style.put("key" + i, "val" + i);
        }

        FotocheckElementDTO elementDTO = new FotocheckElementDTO("text", "campo", "Valor", 0.0, 0.0, 50.0, 10.0, style);

        Set<ConstraintViolation<FotocheckElementDTO>> violations = validator.validate(elementDTO);
        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("style")));
    }

    @Test
    @DisplayName("Bean Validation: FotocheckExportRequestDTO rechaza size > 500 y page < 0")
    void testValidacionPaginacionLimites() {
        FotocheckExportRequestDTO dtoInvalido = new FotocheckExportRequestDTO(
                createDefaultLayout(),
                List.of(createTextElement("campo")),
                List.of(),
                Map.of(),
                null,
                null,
                -1,
                501
        );

        Set<ConstraintViolation<FotocheckExportRequestDTO>> violations = validator.validate(dtoInvalido);
        assertEquals(2, violations.size());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("page")));
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("size")));
    }
}
