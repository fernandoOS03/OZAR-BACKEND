package com.zendov.modulos.fotochecks.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.security.SafeAssetUrlValidator;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventConfigurationRepository;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.formularios.repositories.FormularioCampoRepository;
import com.zendov.modulos.fotochecks.dtos.*;
import com.zendov.modulos.grupos.repositories.GrupoRepository;
import com.zendov.modulos.hoteles.repositories.HotelRepository;
import com.zendov.modulos.usuarios.entities.UsersEntity;
import com.zendov.modulos.usuarios.repositories.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BadgeConfigServiceUniverseConferenceTest {

    @Mock
    private EventoRepository eventoRepository;
    @Mock
    private EventConfigurationRepository configurationRepository;
    @Mock
    private FormularioCampoRepository formularioCampoRepository;
    @Mock
    private GrupoRepository grupoRepository;
    @Mock
    private HotelRepository hotelRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private SafeAssetUrlValidator safeAssetUrlValidator;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private BadgeConfigService service;
    private UUID eventId;
    private EventoEntity evento;

    @BeforeEach
    void setUp() {
        service = new BadgeConfigService(
                eventoRepository,
                configurationRepository,
                formularioCampoRepository,
                grupoRepository,
                hotelRepository,
                userRepository,
                objectMapper,
                safeAssetUrlValidator
        );
        eventId = UUID.randomUUID();
        evento = EventoEntity.builder()
                .id(eventId)
                .nombre("Congreso Internacional")
                .organizadorId(UUID.randomUUID())
                .build();
        when(eventoRepository.findById(eventId)).thenReturn(Optional.of(evento));
    }

    @Test
    @DisplayName("Debe rechazar medidas horizontales (widthCm > heightCm) para UNIVERSE_CONFERENCE")
    void testRechazarMedidasHorizontales() {
        BadgeConfigDTO horizontal = new BadgeConfigDTO(
                2,
                "UNIVERSE_CONFERENCE",
                new BadgeSizeDTO(BadgePreset.CUSTOM, BigDecimal.valueOf(15.0), BigDecimal.valueOf(10.0)),
                new BadgeHeaderDTO(null, true),
                BadgeFixedZonesDTO.defaultUniverseConference(),
                List.of(),
                BadgeBaseStyleDTO.defaultUniverseConference(),
                List.of()
        );

        assertThatThrownBy(() -> service.update(eventId, horizontal))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("el ancho no puede ser mayor que el alto");
    }

    @Test
    @DisplayName("Debe aceptar y persistir configuración vertical válida con fallback de logo de cuenta")
    void testGuardarConfiguracionValida() {
        UsersEntity organizador = UsersEntity.builder()
                .userId(evento.getOrganizadorId())
                .logoUrl("https://r2.zendov.com/logos/organizador.png")
                .build();
        when(userRepository.findById(evento.getOrganizadorId())).thenReturn(Optional.of(organizador));

        EventConfiguration configEntity = EventConfiguration.builder()
                .evento(evento)
                .fotochecksActivo(true)
                .build();
        when(configurationRepository.findByEventoId(eventId)).thenReturn(Optional.of(configEntity));

        BadgeConfigDTO valid = BadgeConfigDTO.defaultUniverseConference();
        BadgeConfigResponseDTO response = service.update(eventId, valid);

        assertThat(response).isNotNull();
        assertThat(response.config().templateCode()).isEqualTo("UNIVERSE_CONFERENCE");
        assertThat(response.config().badge().widthCm()).isLessThanOrEqualTo(response.config().badge().heightCm());
        assertThat(response.accountProfileLogoUrl()).isEqualTo("https://r2.zendov.com/logos/organizador.png");
        verify(configurationRepository).save(any(EventConfiguration.class));
    }

    @Test
    @DisplayName("Debe rechazar variantes con múltiples condiciones o campos no disponibles")
    void testRechazarVarianteInvalida() {
        BadgeConfigDTO invalida = new BadgeConfigDTO(
                2,
                "UNIVERSE_CONFERENCE",
                new BadgeSizeDTO(BadgePreset.A6, BigDecimal.valueOf(10.5), BigDecimal.valueOf(14.8)),
                new BadgeHeaderDTO(null, true),
                BadgeFixedZonesDTO.defaultUniverseConference(),
                List.of(),
                BadgeBaseStyleDTO.defaultUniverseConference(),
                List.of(
                        new BadgeVariantDTO(
                                "var-1",
                                "Invalida",
                                new BadgeConditionDTO("campo.inexistente", ColorRuleOperator.EQUALS, "Valor"),
                                "#FF0000"
                        )
                )
        );

        assertThatThrownBy(() -> service.update(eventId, invalida))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Campo de condición no disponible");
    }

    @Test
    @DisplayName("Debe rechazar variantes con valores de condición duplicados")
    void testRechazarVarianteDuplicada() {
        BadgeConfigDTO duplicada = new BadgeConfigDTO(
                2,
                "UNIVERSE_CONFERENCE",
                new BadgeSizeDTO(BadgePreset.A6, BigDecimal.valueOf(10.5), BigDecimal.valueOf(14.8)),
                new BadgeHeaderDTO(null, true),
                BadgeFixedZonesDTO.defaultUniverseConference(),
                List.of(),
                BadgeBaseStyleDTO.defaultUniverseConference(),
                List.of(
                        new BadgeVariantDTO(
                                "var-1",
                                "Grupo VIP",
                                new BadgeConditionDTO("management.groupName", ColorRuleOperator.EQUALS, "VIP"),
                                "#2E7CF6"
                        ),
                        new BadgeVariantDTO(
                                "var-2",
                                "Otro VIP",
                                new BadgeConditionDTO("management.groupName", ColorRuleOperator.EQUALS, "vip"),
                                "#FF0000"
                        )
                )
        );

        when(eventoRepository.findById(eventId)).thenReturn(Optional.of(evento));

        assertThatThrownBy(() -> service.update(eventId, duplicada))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("No se permiten variantes duplicadas");
    }
}
