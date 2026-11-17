package com.zendov.modulos.fotochecks.services;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.modulos.fotochecks.dtos.BadgeExportRequestDTO;
import com.zendov.modulos.fotochecks.repositories.BadgeParticipantProjection;
import com.zendov.modulos.fotochecks.repositories.BadgeParticipantRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class BadgeParticipantQueryService {

    private final BadgeParticipantRepository repository;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public List<BadgeParticipantSnapshot> findEligible(BadgeExportRequestDTO request) {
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
        return rows.stream().map(this::snapshot).toList();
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
