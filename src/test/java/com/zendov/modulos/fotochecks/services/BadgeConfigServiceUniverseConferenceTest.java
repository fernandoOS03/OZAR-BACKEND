package com.zendov.modulos.fotochecks.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.security.SafeAssetUrlValidator;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventConfigurationRepository;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.formularios.entities.FormularioCampoEntity;
import com.zendov.modulos.formularios.enums.TipoCampoEnum;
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

    @Test
    @DisplayName("Debe aceptar slots liberados ('') y claves de formulario con o sin prefijo 'form.'")
    void testAceptaSlotsLiberadosYClavesSinPrefijo() {
        FormularioCampoEntity campoTalla = FormularioCampoEntity.builder()
                .llave("talla_polo")
                .etiqueta("Talla de Polo")
                .tipo(TipoCampoEnum.SELECT)
                .requerido(false)
                .orden(1)
                .build();
        campoTalla.setOpciones(List.of("S", "M", "L"));
        when(formularioCampoRepository.findAllByOrderByOrdenAsc()).thenReturn(List.of(campoTalla));

        EventConfiguration configEntity = EventConfiguration.builder()
                .evento(evento)
                .fotochecksActivo(true)
                .build();
        when(configurationRepository.findByEventoId(eventId)).thenReturn(Optional.of(configEntity));

        BadgeConfigDTO dto = new BadgeConfigDTO(
                2,
                "UNIVERSE_CONFERENCE",
                new BadgeSizeDTO(BadgePreset.A6, BigDecimal.valueOf(10.5), BigDecimal.valueOf(14.8)),
                new BadgeHeaderDTO(null, true),
                new BadgeFixedZonesDTO("fullName", "", "qr", "talla_polo", ""),
                List.of(
                        new BadgeFieldDTO("talla_polo", "Talla de Polo", "", 1,
                                BigDecimal.valueOf(11.0), true, 1, new FieldFallbackDTO(FallbackMode.HIDE, null))
                ),
                BadgeBaseStyleDTO.defaultUniverseConference(),
                List.of(
                        new BadgeVariantDTO("v-1", "Talla de Polo - M",
                                new BadgeConditionDTO("talla_polo", ColorRuleOperator.EQUALS, "M"), "#059669")
                )
        );

        BadgeConfigResponseDTO response = service.update(eventId, dto);
        assertThat(response.config().fixedZones().subtitleField()).isEmpty();
        assertThat(response.config().variants()).hasSize(1);
        verify(configurationRepository).save(any(EventConfiguration.class));
    }

    @Test
    @DisplayName("Acepta presets verticales CR80, A7, 9X12, 10X15 y CUSTOM")
    void testAceptaPresetsVerticalesYRechazaDesajuste() {
        EventConfiguration configEntity = EventConfiguration.builder()
                .evento(evento)
                .fotochecksActivo(true)
                .build();
        when(configurationRepository.findByEventoId(eventId)).thenReturn(Optional.of(configEntity));

        assertThat(BadgePreset.fromJson("9X12")).isEqualTo(BadgePreset.NINE_BY_TWELVE);
        assertThat(BadgePreset.fromJson("10X15")).isEqualTo(BadgePreset.TEN_BY_FIFTEEN);

        List<BadgeSizeDTO> validSizes = List.of(
                new BadgeSizeDTO(BadgePreset.CR80, BigDecimal.valueOf(5.40), BigDecimal.valueOf(8.56)),
                new BadgeSizeDTO(BadgePreset.A7, BigDecimal.valueOf(7.40), BigDecimal.valueOf(10.50)),
                new BadgeSizeDTO(BadgePreset.NINE_BY_TWELVE, BigDecimal.valueOf(9.00), BigDecimal.valueOf(12.00)),
                new BadgeSizeDTO(BadgePreset.TEN_BY_FIFTEEN, BigDecimal.valueOf(10.00), BigDecimal.valueOf(15.00)),
                new BadgeSizeDTO(BadgePreset.CUSTOM, BigDecimal.valueOf(8.00), BigDecimal.valueOf(12.00))
        );

        for (BadgeSizeDTO size : validSizes) {
            BadgeConfigDTO dto = new BadgeConfigDTO(
                    2, "UNIVERSE_CONFERENCE", size, new BadgeHeaderDTO(null, true),
                    BadgeFixedZonesDTO.defaultUniverseConference(), List.of(),
                    BadgeBaseStyleDTO.defaultUniverseConference(), List.of()
            );
            assertThat(service.update(eventId, dto).config().badge().preset()).isEqualTo(size.preset());
        }

        BadgeConfigDTO mismatched = new BadgeConfigDTO(
                2, "UNIVERSE_CONFERENCE",
                new BadgeSizeDTO(BadgePreset.CR80, BigDecimal.valueOf(6.00), BigDecimal.valueOf(8.56)),
                new BadgeHeaderDTO(null, true),
                BadgeFixedZonesDTO.defaultUniverseConference(), List.of(),
                BadgeBaseStyleDTO.defaultUniverseConference(), List.of()
        );
        assertThatThrownBy(() -> service.update(eventId, mismatched))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("no coinciden con el preset seleccionado");
    }

    @Test
    @DisplayName("Rechaza variantes con condition.value vacío y resuelve nombre de evento limpiamente")
    void testRechazaValorVarianteVacioYResuelveNombreEvento() {
        BadgeConfigDTO blankConditionValue = new BadgeConfigDTO(
                2, "UNIVERSE_CONFERENCE",
                new BadgeSizeDTO(BadgePreset.A6, BigDecimal.valueOf(10.5), BigDecimal.valueOf(14.8)),
                new BadgeHeaderDTO(null, true),
                BadgeFixedZonesDTO.defaultUniverseConference(), List.of(),
                BadgeBaseStyleDTO.defaultUniverseConference(),
                List.of(new BadgeVariantDTO(
                        "v-empty", "Sin valor",
                        new BadgeConditionDTO("management.groupName", ColorRuleOperator.EQUALS, "   "),
                        "#2563EB"
                ))
        );

        assertThatThrownBy(() -> service.update(eventId, blankConditionValue))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("El valor de condición de la variante no puede estar vacío.");

        assertThat(service.resolveEventName(eventId)).isEqualTo("Congreso Internacional");

        UUID missingId = UUID.randomUUID();
        when(eventoRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThat(service.resolveEventName(missingId)).isEmpty();
    }
}
