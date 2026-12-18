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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.IntFunction;
import java.util.function.Predicate;

@Service
public class BadgeParticipantQueryService {

    public static final int MAX_BADGES_POR_EXPORT = 3000;
    public static final int PAGE_SIZE = 500;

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
        if (request.variantId() != null && !request.variantId().isBlank()) {
            List<BadgeVariantDTO> variants = config != null && config.variants() != null ? config.variants() : List.of();
            BadgeVariantDTO targetVariant = variants.stream()
                    .filter(v -> request.variantId().equals(v.id()))
                    .findFirst()
                    .orElseThrow(() -> new BadRequestException("Variante de fotocheck no encontrada: " + request.variantId()));

            return loadPaginatedFiltered(
                    offset -> repository.findAllEligiblePaginated(PAGE_SIZE, offset),
                    snapshot -> fieldResolver.matchesVariant(snapshot, targetVariant)
            );
        }
        if (Boolean.TRUE.equals(request.allVariants())) {
            List<BadgeVariantDTO> variants = config != null && config.variants() != null ? config.variants() : List.of();
            if (variants.isEmpty()) {
                return List.of();
            }
            return loadPaginatedFiltered(
                    offset -> repository.findAllEligiblePaginated(PAGE_SIZE, offset),
                    snapshot -> variants.stream().anyMatch(v -> fieldResolver.matchesVariant(snapshot, v))
            );
        }
        if (Boolean.TRUE.equals(request.all())) {
            long total = repository.countAllEligible();
            if (total > MAX_BADGES_POR_EXPORT) {
                throw maxLimitExceededException();
            }
            if (total == 0) {
                return List.of();
            }
            return loadPaginatedFiltered(
                    offset -> repository.findAllEligiblePaginated(PAGE_SIZE, offset),
                    snapshot -> true
            );
        }
        if (request.groupId() != null) {
            long total = repository.countEligibleByGroup(request.groupId());
            if (total > MAX_BADGES_POR_EXPORT) {
                throw maxLimitExceededException();
            }
            if (total == 0) {
                return List.of();
            }
            return loadPaginatedFiltered(
                    offset -> repository.findEligibleByGroupPaginated(request.groupId(), PAGE_SIZE, offset),
                    snapshot -> true
            );
        }
        if (request.participantIds() != null && !request.participantIds().isEmpty()) {
            long total = repository.countEligibleByIds(request.participantIds());
            if (total > MAX_BADGES_POR_EXPORT) {
                throw maxLimitExceededException();
            }
            if (total == 0) {
                return List.of();
            }
            return loadPaginatedFiltered(
                    offset -> repository.findEligibleByIdsPaginated(request.participantIds(), PAGE_SIZE, offset),
                    snapshot -> true
            );
        }
        return List.of();
    }

    private List<BadgeParticipantSnapshot> loadPaginatedFiltered(
            IntFunction<List<BadgeParticipantProjection>> pageFetcher,
            Predicate<BadgeParticipantSnapshot> filter
    ) {
        List<BadgeParticipantSnapshot> matched = new ArrayList<>();
        int offset = 0;
        while (true) {
            List<BadgeParticipantProjection> page = pageFetcher.apply(offset);
            if (page == null || page.isEmpty()) {
                break;
            }
            for (BadgeParticipantProjection row : page) {
                BadgeParticipantSnapshot snapshot = snapshot(row);
                if (filter.test(snapshot)) {
                    matched.add(snapshot);
                    if (matched.size() > MAX_BADGES_POR_EXPORT) {
                        throw maxLimitExceededException();
                    }
                }
            }
            if (page.size() < PAGE_SIZE) {
                break;
            }
            offset += page.size();
        }
        return matched;
    }

    private BadRequestException maxLimitExceededException() {
        return new BadRequestException("El lote supera el límite máximo permitido de "
                + MAX_BADGES_POR_EXPORT + " fotochecks por exportación. Exporta por grupo o variante.");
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
