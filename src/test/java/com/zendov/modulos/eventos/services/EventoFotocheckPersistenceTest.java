package com.zendov.modulos.eventos.services;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.multitenancy.TenantMigrationService;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.core.security.services.EventModuleCapabilityService;
import com.zendov.modulos.eventos.dtos.EventoRequestDTO;
import com.zendov.modulos.eventos.dtos.EventoResponseDTO;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.formularios.repositories.FormularioCampoRepository;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.reportes.services.ReportesService;
import com.zendov.shared.enums.ModuloEnum;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.sql.DataSource;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EventoFotocheckPersistenceTest {

    @Mock
    private EventoRepository eventoRepository;

    @Mock
    private TenantMigrationService tenantMigrationService;

    @Mock
    private FormularioCampoRepository formularioCampoRepository;

    @Mock
    private ParticipantRepository participantRepository;

    @Mock
    private ParticipantStateContextService participantStateContextService;

    @Mock
    private ReportesService reportesService;

    @Mock
    private DataSource dataSource;

    @Mock
    private TenantRunner tenantRunner;

    @Mock
    private com.zendov.modulos.eventos.repositories.EventConfigurationRepository eventConfigurationRepository;

    @Mock
    private EventModuleCapabilityService eventModuleCapabilityService;

    @InjectMocks
    private EventoService eventoService;

    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule());
    }

    @Test
    @DisplayName("EventoResponseDTO serializa requiereFotochecks y requiere_fotochecks (evita undefined en frontend)")
    void testEventoResponseDTOSerialization() throws Exception {
        EventoResponseDTO dto = new EventoResponseDTO();
        dto.setId(UUID.randomUUID());
        dto.setNombre("Retiro 2026");
        dto.setRequiereFotochecks(true);

        String json = objectMapper.writeValueAsString(dto);
        JsonNode node = objectMapper.readTree(json);

        // Ambas claves deben estar presentes y ser true
        assertTrue(node.has("requiereFotochecks"), "Debe tener clave camelCase 'requiereFotochecks'");
        assertTrue(node.get("requiereFotochecks").asBoolean());

        assertTrue(node.has("requiere_fotochecks"), "Debe tener clave snake_case 'requiere_fotochecks'");
        assertTrue(node.get("requiere_fotochecks").asBoolean());
    }

    @Test
    @DisplayName("EventoRequestDTO deserializa requiere_fotochecks (snake_case) y requiereFotochecks (camelCase)")
    void testEventoRequestDTODeserialization() throws Exception {
        String jsonSnake = """
                {
                    "nombre": "Congreso 2026",
                    "slug": "congreso-2026",
                    "fechaInicio": "2026-11-01",
                    "fechaFin": "2026-11-05",
                    "requiere_fotochecks": true
                }
                """;
        EventoRequestDTO dto1 = objectMapper.readValue(jsonSnake, EventoRequestDTO.class);
        assertTrue(dto1.isRequiereFotochecks());

        String jsonSnakeFalse = """
                {
                    "nombre": "Congreso 2026",
                    "slug": "congreso-2026",
                    "fechaInicio": "2026-11-01",
                    "fechaFin": "2026-11-05",
                    "requiere_fotochecks": false
                }
                """;
        EventoRequestDTO dto2 = objectMapper.readValue(jsonSnakeFalse, EventoRequestDTO.class);
        assertFalse(dto2.isRequiereFotochecks());

        String jsonCamel = """
                {
                    "nombre": "Congreso 2026",
                    "slug": "congreso-2026",
                    "fechaInicio": "2026-11-01",
                    "fechaFin": "2026-11-05",
                    "requiereFotochecks": true
                }
                """;
        EventoRequestDTO dto3 = objectMapper.readValue(jsonCamel, EventoRequestDTO.class);
        assertTrue(dto3.isRequiereFotochecks());
    }

    @Test
    @DisplayName("EventoService.obtenerEventoPorId mapea requiereFotochecks y modulosHabilitados con fotochecks")
    void testObtenerEventoPorIdMapeaFotochecks() {
        UUID id = UUID.randomUUID();
        EventoEntity entidad = new EventoEntity();
        entidad.setId(id);
        entidad.setNombre("Jornada Juvenil");
        entidad.setSlug("jornada-juvenil");
        entidad.setFechaInicio(LocalDate.now());
        entidad.setFechaFin(LocalDate.now().plusDays(2));
        entidad.setActivo(true);
        entidad.setTenantId("evt_jornada_juvenil");
        entidad.setRequiereFotochecks(true);

        when(eventoRepository.findById(id)).thenReturn(Optional.of(entidad));

        EventoResponseDTO response = eventoService.obtenerEventoPorId(id);

        assertNotNull(response);
        assertTrue(response.isRequiereFotochecks());
        assertTrue(response.isRequiere_fotochecks());
        assertNotNull(response.getModulosHabilitados());
        assertTrue(response.getModulosHabilitados().containsKey("fotochecks"));
    }

    @Test
    @DisplayName("EventModuleCapabilityService evalúa correctamente ModuloEnum.FOTOCHECKS")
    void testEventModuleCapabilityServiceFotochecks() {
        EventModuleCapabilityService capabilityService = new EventModuleCapabilityService(eventoRepository);

        EventoEntity conFotocheck = new EventoEntity();
        conFotocheck.setRequiereFotochecks(true);
        assertTrue(capabilityService.isModuleEnabledForEntity(conFotocheck, ModuloEnum.FOTOCHECKS));

        EventoEntity sinFotocheck = new EventoEntity();
        sinFotocheck.setRequiereFotochecks(false);
        assertFalse(capabilityService.isModuleEnabledForEntity(sinFotocheck, ModuloEnum.FOTOCHECKS));
    }
}
