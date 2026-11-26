package com.zendov.modulos.fotochecks.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.modulos.fotochecks.dtos.BadgeBaseStyleDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeConditionDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeConfigDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeExportRequestDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeFixedZonesDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeHeaderDTO;
import com.zendov.modulos.fotochecks.dtos.BadgePreset;
import com.zendov.modulos.fotochecks.dtos.BadgeSizeDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeVariantDTO;
import com.zendov.modulos.fotochecks.dtos.ColorRuleOperator;
import com.zendov.modulos.fotochecks.repositories.BadgeParticipantProjection;
import com.zendov.modulos.fotochecks.repositories.BadgeParticipantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BadgeParticipantQueryServiceTest {

    @Mock
    private BadgeParticipantRepository repository;

    private BadgeParticipantQueryService service;

    private record StubProjection(
            UUID participantId,
            String groupName,
            String hotelName,
            String roomNumber,
            String dynamicAnswers
    ) implements BadgeParticipantProjection {
        @Override
        public UUID getParticipantId() { return participantId; }
        @Override
        public String getGroupName() { return groupName; }
        @Override
        public String getHotelName() { return hotelName; }
        @Override
        public String getRoomNumber() { return roomNumber; }
        @Override
        public String getDynamicAnswers() { return dynamicAnswers; }
    }

    @BeforeEach
    void setUp() {
        service = new BadgeParticipantQueryService(
                repository,
                new ObjectMapper(),
                new BadgeParticipantFieldResolver()
        );
    }

    @Test
    @DisplayName("Selector all=true consulta todos los elegibles")
    void testSelectorAll() {
        UUID id1 = UUID.randomUUID();
        when(repository.findAllEligible()).thenReturn(List.of(
                new StubProjection(id1, "VIP", "Hotel Sol", "101", "{\"fullName\":\"Ana\"}")
        ));

        BadgeExportRequestDTO req = new BadgeExportRequestDTO(null, null, true, null, null, null);
        List<BadgeParticipantQueryService.BadgeParticipantSnapshot> result = service.findEligible(req);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).participantId()).isEqualTo(id1);
        assertThat(result.get(0).groupName()).isEqualTo("VIP");
        verify(repository).findAllEligible();
    }

    @Test
    @DisplayName("Selector groupId filtra por grupo")
    void testSelectorGroupId() {
        UUID groupId = UUID.randomUUID();
        UUID id1 = UUID.randomUUID();
        when(repository.findEligibleByGroup(groupId)).thenReturn(List.of(
                new StubProjection(id1, "Jóvenes", null, null, "{\"nombres\":\"Luis\"}")
        ));

        BadgeExportRequestDTO req = new BadgeExportRequestDTO(null, groupId, null, null, null, null);
        List<BadgeParticipantQueryService.BadgeParticipantSnapshot> result = service.findEligible(req);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).participantId()).isEqualTo(id1);
        verify(repository).findEligibleByGroup(groupId);
    }

    @Test
    @DisplayName("Selector participantIds consulta por IDs específicos")
    void testSelectorParticipantIds() {
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();
        List<UUID> ids = List.of(id1, id2);
        when(repository.findEligibleByIds(ids)).thenReturn(List.of(
                new StubProjection(id1, null, null, null, "{}"),
                new StubProjection(id2, null, null, null, "{}")
        ));

        BadgeExportRequestDTO req = new BadgeExportRequestDTO(ids, null, null, null, null, null);
        List<BadgeParticipantQueryService.BadgeParticipantSnapshot> result = service.findEligible(req);

        assertThat(result).hasSize(2);
        verify(repository).findEligibleByIds(ids);
    }

    @Test
    @DisplayName("Selector variantId filtra elegibles usando BadgeParticipantFieldResolver incluyendo país ISO vs Perú")
    void testSelectorVariantIdFiltersMatchingParticipants() {
        UUID peId = UUID.randomUUID();
        UUID coId = UUID.randomUUID();
        when(repository.findAllEligible()).thenReturn(List.of(
                new StubProjection(peId, "VIP", "Sonesta", "301", "{\"pais\":\"PE\"}"),
                new StubProjection(coId, "VIP", "Sonesta", "302", "{\"pais\":\"CO\"}")
        ));

        BadgeConfigDTO config = configWithVariants(List.of(
                new BadgeVariantDTO("v-peru", "País - Perú",
                        new BadgeConditionDTO("pais", ColorRuleOperator.EQUALS, "Perú"), "#059669")
        ));

        BadgeExportRequestDTO req = new BadgeExportRequestDTO(null, null, null, "v-peru", null, null);
        List<BadgeParticipantQueryService.BadgeParticipantSnapshot> result = service.findEligible(req, config);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).participantId()).isEqualTo(peId);
    }

    @Test
    @DisplayName("Selector variantId inexistente lanza BadRequestException")
    void testSelectorMissingVariantThrowsBadRequest() {
        BadgeConfigDTO config = configWithVariants(List.of(
                new BadgeVariantDTO("v-peru", "País - Perú",
                        new BadgeConditionDTO("pais", ColorRuleOperator.EQUALS, "Perú"), "#059669")
        ));
        BadgeExportRequestDTO req = new BadgeExportRequestDTO(null, null, null, "no-existe", null, null);

        assertThatThrownBy(() -> service.findEligible(req, config))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Variante de fotocheck no encontrada: no-existe");
        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("Selector allVariants=true excluye participantes sin coincidencia y retorna vacío si no hay variantes")
    void testSelectorAllVariants() {
        BadgeConfigDTO emptyVariantsConfig = configWithVariants(List.of());
        BadgeExportRequestDTO req = new BadgeExportRequestDTO(null, null, null, null, true, null);

        assertThat(service.findEligible(req, emptyVariantsConfig)).isEmpty();
        verifyNoInteractions(repository);

        UUID vipId = UUID.randomUUID();
        UUID generalId = UUID.randomUUID();
        UUID hotelId = UUID.randomUUID();
        when(repository.findAllEligible()).thenReturn(List.of(
                new StubProjection(vipId, "VIP", null, null, "{}"),
                new StubProjection(generalId, "Regular", "Otro Hotel", "10", "{}"),
                new StubProjection(hotelId, "Regular", "Sonesta", "205", "{}")
        ));

        BadgeConfigDTO config = configWithVariants(List.of(
                new BadgeVariantDTO("v1", "VIP",
                        new BadgeConditionDTO("management.groupName", ColorRuleOperator.EQUALS, "VIP"), "#2563EB"),
                new BadgeVariantDTO("v2", "Sonesta",
                        new BadgeConditionDTO("management.hotelName", ColorRuleOperator.EQUALS, "Sonesta"), "#059669")
        ));

        List<BadgeParticipantQueryService.BadgeParticipantSnapshot> matched = service.findEligible(req, config);
        assertThat(matched)
                .extracting(BadgeParticipantQueryService.BadgeParticipantSnapshot::participantId)
                .containsExactly(vipId, hotelId);
    }

    @Test
    @DisplayName("P-09: Lanza BadRequestException cuando los elegibles superan el límite de 3000 fotochecks")
    void testFindEligibleExceedingMaxLimitThrowsBadRequest() {
        List<BadgeParticipantProjection> rows = new java.util.ArrayList<>(3001);
        for (int i = 0; i < 3001; i++) {
            rows.add(new StubProjection(UUID.randomUUID(), "VIP", null, null, "{}"));
        }
        when(repository.findAllEligible()).thenReturn(rows);

        BadgeExportRequestDTO req = new BadgeExportRequestDTO(null, null, true, null, null, null);
        assertThatThrownBy(() -> service.findEligible(req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("3000");
    }

    private BadgeConfigDTO configWithVariants(List<BadgeVariantDTO> variants) {
        return new BadgeConfigDTO(
                2,
                "UNIVERSE_CONFERENCE",
                new BadgeSizeDTO(BadgePreset.A6, BigDecimal.valueOf(10.5), BigDecimal.valueOf(14.8)),
                new BadgeHeaderDTO(null, true),
                BadgeFixedZonesDTO.defaultUniverseConference(),
                List.of(),
                BadgeBaseStyleDTO.defaultUniverseConference(),
                variants
        );
    }
}
