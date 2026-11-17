package com.zendov.modulos.fotochecks.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.modulos.fotochecks.dtos.BadgeConfigDTO;
import com.zendov.modulos.fotochecks.dtos.PageConfigDTO;
import com.zendov.modulos.fotochecks.dtos.PageFormat;
import com.zendov.modulos.fotochecks.dtos.PageOrientation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BadgePdfRendererServiceTest {

    @Mock
    private BadgeConfigService badgeConfigService;

    private BadgePdfRendererService service;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        service = new BadgePdfRendererService(badgeConfigService);
    }

    @Test
    @DisplayName("Renderiza PDF con participantes sin lanzar excepción y actualiza progreso")
    void testRenderConParticipantes() {
        UUID eventId = UUID.randomUUID();
        BadgeConfigDTO config = BadgeConfigDTO.defaultUniverseConference();
        PageConfigDTO pageConfig = new PageConfigDTO(
                PageFormat.A4, PageOrientation.PORTRAIT, BigDecimal.valueOf(0.5), BigDecimal.valueOf(0.2), true
        );

        when(badgeConfigService.resolveEffectiveLogoUrl(any(), any())).thenReturn(null);

        BadgeParticipantQueryService.BadgeParticipantSnapshot p1 = new BadgeParticipantQueryService.BadgeParticipantSnapshot(
                UUID.randomUUID(), "Grupo VIP", "Hotel Sol", "101",
                objectMapper.createObjectNode().put("fullName", "Juan Perez")
        );

        AtomicInteger lastProgress = new AtomicInteger();
        byte[] pdf = service.render(eventId, config, pageConfig, List.of(p1), lastProgress::set);

        assertThat(pdf).isNotNull();
        assertThat(pdf.length).isGreaterThan(0);
        assertThat(lastProgress.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("Lanza BadRequestException amigable cuando participants está vacío")
    void testRenderVacio() {
        UUID eventId = UUID.randomUUID();
        BadgeConfigDTO config = BadgeConfigDTO.defaultUniverseConference();
        PageConfigDTO pageConfig = new PageConfigDTO(
                PageFormat.A4, PageOrientation.PORTRAIT, BigDecimal.valueOf(0.5), BigDecimal.valueOf(0.2), true
        );

        assertThatThrownBy(() -> service.render(eventId, config, pageConfig, List.of()))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("No se encontraron participantes registrados para generar los fotochecks.");
    }
}
