package com.zendov.modulos.fotochecks.controllers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.exceptions.GlobalExceptionHandler;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.fotochecks.dtos.AvailableBadgeFieldDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeConfigDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeConfigResponseDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeFieldSource;
import com.zendov.modulos.fotochecks.dtos.BadgeFieldValueType;
import com.zendov.modulos.fotochecks.services.BadgeConfigService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class BadgeConfigControllerTest {

    @Mock
    private BadgeConfigService badgeConfigService;

    @Mock
    private TenantOwnershipGuard tenantOwnershipGuard;

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        BadgeConfigController controller = new BadgeConfigController(badgeConfigService, tenantOwnershipGuard);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("GET /badge-config valida ownership y devuelve configuración activa")
    void testGetConfig() throws Exception {
        UUID eventId = UUID.randomUUID();
        BadgeConfigDTO config = BadgeConfigDTO.defaultUniverseConference();
        BadgeConfigResponseDTO dto = new BadgeConfigResponseDTO(eventId, true, config, "https://cdn/org.png");
        when(badgeConfigService.get(eventId)).thenReturn(dto);

        mockMvc.perform(get("/api/v1/eventos/{eventId}/badge-config", eventId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventId", is(eventId.toString())))
                .andExpect(jsonPath("$.enabled", is(true)))
                .andExpect(jsonPath("$.config.templateCode", is("UNIVERSE_CONFERENCE")))
                .andExpect(jsonPath("$.accountProfileLogoUrl", is("https://cdn/org.png")));

        verify(tenantOwnershipGuard).assertCurrentUserOwnsEvento(eventId);
        verify(badgeConfigService).get(eventId);
    }

    @Test
    @DisplayName("GET /badge-config/available-fields devuelve catálogo disponible tras validar ownership")
    void testGetAvailableFields() throws Exception {
        UUID eventId = UUID.randomUUID();
        List<AvailableBadgeFieldDTO> fields = List.of(
                new AvailableBadgeFieldDTO("fullName", "Nombre completo", BadgeFieldSource.SYSTEM,
                        BadgeFieldValueType.TEXT, true, true, false, List.of()),
                new AvailableBadgeFieldDTO("management.groupName", "Grupo", BadgeFieldSource.MANAGEMENT,
                        BadgeFieldValueType.TEXT, false, true, true, List.of("VIP", "Staff"))
        );
        when(badgeConfigService.availableFields(eventId)).thenReturn(fields);

        mockMvc.perform(get("/api/v1/eventos/{eventId}/badge-config/available-fields", eventId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields", hasSize(2)))
                .andExpect(jsonPath("$.fields[0].key", is("fullName")))
                .andExpect(jsonPath("$.fields[1].options", hasSize(2)));

        verify(tenantOwnershipGuard).assertCurrentUserOwnsEvento(eventId);
        verify(badgeConfigService).availableFields(eventId);
    }

    @Test
    @DisplayName("PUT /badge-config acepta DTO válido y rechaza DTO inválido con 400")
    void testUpdateConfigValidAndInvalid() throws Exception {
        UUID eventId = UUID.randomUUID();
        BadgeConfigDTO validConfig = BadgeConfigDTO.defaultUniverseConference();
        BadgeConfigResponseDTO responseDto = new BadgeConfigResponseDTO(eventId, true, validConfig);
        when(badgeConfigService.update(eq(eventId), any(BadgeConfigDTO.class))).thenReturn(responseDto);

        mockMvc.perform(put("/api/v1/eventos/{eventId}/badge-config", eventId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validConfig)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.config.schemaVersion", is(2)));

        verify(tenantOwnershipGuard).assertCurrentUserOwnsEvento(eventId);
        verify(badgeConfigService).update(eq(eventId), any(BadgeConfigDTO.class));

        // JSON inválido: schemaVersion nulo, templateCode vacío y badge nulo
        mockMvc.perform(put("/api/v1/eventos/{eventId}/badge-config", eventId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"schemaVersion\":null,\"templateCode\":\"\",\"badge\":null}"))
                .andExpect(status().isBadRequest());

        verifyNoMoreInteractions(tenantOwnershipGuard, badgeConfigService);
    }
}
