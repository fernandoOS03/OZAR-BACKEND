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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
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
    @DisplayName("Selector all=true verifica conteo previo y pagina en chunks de 500")
    void testSelectorAllPaginated() {
        UUID id1 = UUID.randomUUID();
        when(repository.countAllEligible()).thenReturn(1L);
        when(repository.findAllEligiblePaginated(BadgeParticipantQueryService.PAGE_SIZE, 0))
                .thenReturn(List.of(new StubProjection(id1, "VIP", "Hotel Sol", "101", "{\"fullName\":\"Ana\"}")));

        BadgeExportRequestDTO req = new BadgeExportRequestDTO(null, null, true, null, null, null);
        List<BadgeParticipantQueryService.BadgeParticipantSnapshot> result = service.findEligible(req);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).participantId()).isEqualTo(id1);
        assertThat(result.get(0).groupName()).isEqualTo("VIP");
        verify(repository).countAllEligible();
        verify(repository).findAllEligiblePaginated(BadgeParticipantQueryService.PAGE_SIZE, 0);
    }

    @Test
    @DisplayName("A-04: Selector all=true combina múltiples páginas de 500 filas")
    void testSelectorAllMultiplePages() {
        List<BadgeParticipantProjection> page1 = new ArrayList<>(500);
        for (int i = 0; i < 500; i++) {
            page1.add(new StubProjection(UUID.randomUUID(), "VIP", "Hotel", "100", "{}"));
        }
        List<BadgeParticipantProjection> page2 = List.of(
                new StubProjection(UUID.randomUUID(), "VIP", "Hotel", "200", "{}"),
                new StubProjection(UUID.randomUUID(), "VIP", "Hotel", "201", "{}")
        );

        when(repository.countAllEligible()).thenReturn(502L);
        when(repository.findAllEligiblePaginated(500, 0)).thenReturn(page1);
        when(repository.findAllEligiblePaginated(500, 500)).thenReturn(page2);

        BadgeExportRequestDTO req = new BadgeExportRequestDTO(null, null, true, null, null, null);
        List<BadgeParticipantQueryService.BadgeParticipantSnapshot> result = service.findEligible(req);

        assertThat(result).hasSize(502);
        verify(repository).findAllEligiblePaginated(500, 0);
        verify(repository).findAllEligiblePaginated(500, 500);
    }

    @Test
    @DisplayName("Selector groupId filtra por grupo con pre-conteo y paginación acotada")
    void testSelectorGroupId() {
        UUID groupId = UUID.randomUUID();
        UUID id1 = UUID.randomUUID();
        when(repository.countEligibleByGroup(groupId)).thenReturn(1L);
        when(repository.findEligibleByGroupPaginated(groupId, BadgeParticipantQueryService.PAGE_SIZE, 0))
                .thenReturn(List.of(new StubProjection(id1, "Jóvenes", null, null, "{\"nombres\":\"Luis\"}")));

        BadgeExportRequestDTO req = new BadgeExportRequestDTO(null, groupId, null, null, null, null);
        List<BadgeParticipantQueryService.BadgeParticipantSnapshot> result = service.findEligible(req);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).participantId()).isEqualTo(id1);
        verify(repository).countEligibleByGroup(groupId);
        verify(repository).findEligibleByGroupPaginated(groupId, BadgeParticipantQueryService.PAGE_SIZE, 0);
    }

    @Test
    @DisplayName("Selector participantIds consulta por IDs específicos con pre-conteo y paginación")
    void testSelectorParticipantIds() {
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();
        List<UUID> ids = List.of(id1, id2);
        when(repository.countEligibleByIds(ids)).thenReturn(2L);
        when(repository.findEligibleByIdsPaginated(ids, BadgeParticipantQueryService.PAGE_SIZE, 0))
                .thenReturn(List.of(
                        new StubProjection(id1, null, null, null, "{}"),
                        new StubProjection(id2, null, null, null, "{}")
                ));

        BadgeExportRequestDTO req = new BadgeExportRequestDTO(ids, null, null, null, null, null);
        List<BadgeParticipantQueryService.BadgeParticipantSnapshot> result = service.findEligible(req);

        assertThat(result).hasSize(2);
        verify(repository).countEligibleByIds(ids);
        verify(repository).findEligibleByIdsPaginated(ids, BadgeParticipantQueryService.PAGE_SIZE, 0);
    }

    @Test
    @DisplayName("Selector variantId filtra elegibles usando BadgeParticipantFieldResolver incluyendo país ISO vs Perú")
    void testSelectorVariantIdFiltersMatchingParticipants() {
        UUID peId = UUID.randomUUID();
        UUID coId = UUID.randomUUID();
        when(repository.findAllEligiblePaginated(BadgeParticipantQueryService.PAGE_SIZE, 0)).thenReturn(List.of(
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
        when(repository.findAllEligiblePaginated(BadgeParticipantQueryService.PAGE_SIZE, 0)).thenReturn(List.of(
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
    @DisplayName("A-04 / P-09: Pre-count rechaza inmediatamente > 3000 sin cargar filas ni parsear JSONB")
    void testPreCountRejectsOverMaxLimitWithoutFetchingRows() {
        when(repository.countAllEligible()).thenReturn(3001L);
        BadgeExportRequestDTO reqAll = new BadgeExportRequestDTO(null, null, true, null, null, null);
        assertThatThrownBy(() -> service.findEligible(reqAll))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("3000");
        verify(repository, never()).findAllEligiblePaginated(anyInt(), anyInt());

        UUID groupId = UUID.randomUUID();
        when(repository.countEligibleByGroup(groupId)).thenReturn(3001L);
        BadgeExportRequestDTO reqGroup = new BadgeExportRequestDTO(null, groupId, null, null, null, null);
        assertThatThrownBy(() -> service.findEligible(reqGroup))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("3000");
        verify(repository, never()).findEligibleByGroupPaginated(eq(groupId), anyInt(), anyInt());

        List<UUID> ids = List.of(UUID.randomUUID());
        when(repository.countEligibleByIds(ids)).thenReturn(3001L);
        BadgeExportRequestDTO reqIds = new BadgeExportRequestDTO(ids, null, null, null, null, null);
        assertThatThrownBy(() -> service.findEligible(reqIds))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("3000");
        verify(repository, never()).findEligibleByIdsPaginated(eq(ids), anyInt(), anyInt());
    }

    @Test
    @DisplayName("A-04: variantId aborta inmediatamente al superar 3000 coincidencias sin seguir paginando")
    void testVariantAbortsEarlyWhenMatchedExceedsMaxLimit() {
        BadgeConfigDTO config = configWithVariants(List.of(
                new BadgeVariantDTO("v-vip", "VIP",
                        new BadgeConditionDTO("management.groupName", ColorRuleOperator.EQUALS, "VIP"), "#2563EB")
        ));

        for (int pageIdx = 0; pageIdx < 6; pageIdx++) {
            List<BadgeParticipantProjection> page = new ArrayList<>(500);
            for (int i = 0; i < 500; i++) {
                page.add(new StubProjection(UUID.randomUUID(), "VIP", null, null, "{}"));
            }
            when(repository.findAllEligiblePaginated(500, pageIdx * 500)).thenReturn(page);
        }
        List<BadgeParticipantProjection> seventhPage = List.of(
                new StubProjection(UUID.randomUUID(), "VIP", null, null, "{}")
        );
        when(repository.findAllEligiblePaginated(500, 3000)).thenReturn(seventhPage);

        BadgeExportRequestDTO req = new BadgeExportRequestDTO(null, null, null, "v-vip", null, null);
        assertThatThrownBy(() -> service.findEligible(req, config))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("3000");
        verify(repository, never()).findAllEligiblePaginated(500, 3500);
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
