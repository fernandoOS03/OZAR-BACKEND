package com.zendov.modulos.fotochecks.services;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.modulos.fotochecks.dtos.BadgeConfigDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeExportRequestDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeVariantDTO;
import com.zendov.modulos.fotochecks.repositories.BadgeParticipantProjection;
import com.zendov.modulos.fotochecks.repositories.BadgeParticipantRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class BadgeParticipantQueryService {

    public static final int MAX_BADGES_POR_EXPORT = 3000;

    private final BadgeParticipantRepository repository;
    private final ObjectMapper objectMapper;
    private final BadgeParticipantFieldResolver fieldResolver;

    @Autowired
    public BadgeParticipantQueryService(
            BadgeParticipantRepository repository,
            ObjectMapper objectMapper,
            BadgeParticipantFieldResolver fieldResolver
    ) {
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.fieldResolver = fieldResolver != null ? fieldResolver : new BadgeParticipantFieldResolver();
    }

    public BadgeParticipantQueryService(
            BadgeParticipantRepository repository,
            ObjectMapper objectMapper
    ) {
        this(repository, objectMapper, new BadgeParticipantFieldResolver());
    }

    @Transactional(readOnly = true)
    public List<BadgeParticipantSnapshot> findEligible(BadgeExportRequestDTO request) {
        return findEligible(request, null);
    }

    @Transactional(readOnly = true)
    public List<BadgeParticipantSnapshot> findEligible(BadgeExportRequestDTO request, BadgeConfigDTO config) {
        List<BadgeParticipantSnapshot> result;
        if (request.variantId() != null && !request.variantId().isBlank()) {
            List<BadgeVariantDTO> variants = config != null && config.variants() != null ? config.variants() : List.of();
            BadgeVariantDTO targetVariant = variants.stream()
                    .filter(v -> request.variantId().equals(v.id()))
                    .findFirst()
                    .orElseThrow(() -> new BadRequestException("Variante de fotocheck no encontrada: " + request.variantId()));

            result = repository.findAllEligible().stream()
                    .map(this::snapshot)
                    .filter(snapshot -> fieldResolver.matchesVariant(snapshot, targetVariant))
                    .toList();
        } else if (Boolean.TRUE.equals(request.allVariants())) {
            List<BadgeVariantDTO> variants = config != null && config.variants() != null ? config.variants() : List.of();
            if (variants.isEmpty()) {
                return List.of();
            }
            result = repository.findAllEligible().stream()
                    .map(this::snapshot)
                    .filter(snapshot -> variants.stream().anyMatch(v -> fieldResolver.matchesVariant(snapshot, v)))
                    .toList();
        } else {
            List<BadgeParticipantProjection> rows;
            if (Boolean.TRUE.equals(request.all())) {
                rows = repository.findAllEligible();
            } else if (request.groupId() != null) {
                rows = repository.findEligibleByGroup(request.groupId());
            } else if (request.participantIds() != null && !request.participantIds().isEmpty()) {
                rows = repository.findEligibleByIds(request.participantIds());
            } else {
                rows = List.of();
            }
            result = rows.stream().map(this::snapshot).toList();
        }

        if (result.size() > MAX_BADGES_POR_EXPORT) {
            throw new BadRequestException("El lote supera el límite máximo permitido de "
                    + MAX_BADGES_POR_EXPORT + " fotochecks por exportación. Exporta por grupo o variante.");
        }
        return result;
    }

    private BadgeParticipantSnapshot snapshot(BadgeParticipantProjection row) {
        try {
            JsonNode answers = objectMapper.readTree(row.getDynamicAnswers());
            return new BadgeParticipantSnapshot(row.getParticipantId(), row.getGroupName(),
                    row.getHotelName(), row.getRoomNumber(), answers);
        } catch (Exception exception) {
            throw new IllegalStateException("No se pudieron leer respuestas dinámicas del participante "
                    + row.getParticipantId(), exception);
        }
    }

    public record BadgeParticipantSnapshot(
            UUID participantId,
            String groupName,
            String hotelName,
            String roomNumber,
            JsonNode dynamicAnswers
    ) {}
}
