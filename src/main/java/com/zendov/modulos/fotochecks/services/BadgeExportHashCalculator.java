package com.zendov.modulos.fotochecks.services;

import com.zendov.modulos.fotochecks.dtos.BadgeExportRequestDTO;
import com.zendov.modulos.fotochecks.dtos.FotocheckExportRequestDTO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * Calculador de hash SHA-256 determinista para idempotencia y caché de PDFs de fotochecks.
 * Combina determinísticamente: (eventId + config.updatedAt + exportRequestParams + maxParticipantUpdatedAt).
 */
@Slf4j
@Component
public class BadgeExportHashCalculator {

    public String calculateHash(
            UUID eventId,
            Instant configUpdatedAt,
            BadgeExportRequestDTO request,
            Instant maxParticipantUpdatedAt
    ) {
        String eventIdStr = eventId != null ? eventId.toString() : "null";
        String configUpdatedStr = configUpdatedAt != null ? configUpdatedAt.toString() : "epoch";
        String maxParticipantStr = maxParticipantUpdatedAt != null ? maxParticipantUpdatedAt.toString() : "empty";

        StringBuilder paramsBuilder = new StringBuilder();
        if (request != null) {
            paramsBuilder.append("all=").append(request.all()).append(";");
            paramsBuilder.append("groupId=").append(request.groupId()).append(";");
            if (request.participantIds() != null) {
                List<String> sortedIds = request.participantIds().stream()
                        .map(UUID::toString)
                        .sorted()
                        .toList();
                paramsBuilder.append("participantIds=").append(sortedIds).append(";");
            }
            if (request.pageConfig() != null) {
                paramsBuilder.append("format=").append(request.pageConfig().format()).append(";");
                paramsBuilder.append("orientation=").append(request.pageConfig().orientation()).append(";");
                paramsBuilder.append("margin=").append(request.pageConfig().marginCm()).append(";");
                paramsBuilder.append("gap=").append(request.pageConfig().gapCm()).append(";");
                paramsBuilder.append("cropMarks=").append(request.pageConfig().cropMarks()).append(";");
            }
        }

        String input = eventIdStr + "|" + configUpdatedStr + "|" + paramsBuilder + "|" + maxParticipantStr;
        return sha256Hex(input);
    }

    public String calculateHash(
            UUID eventId,
            Instant configUpdatedAt,
            FotocheckExportRequestDTO request,
            Instant maxParticipantUpdatedAt
    ) {
        String eventIdStr = eventId != null ? eventId.toString() : "null";
        String configUpdatedStr = configUpdatedAt != null ? configUpdatedAt.toString() : "epoch";
        String maxParticipantStr = maxParticipantUpdatedAt != null ? maxParticipantUpdatedAt.toString() : "empty";

        StringBuilder paramsBuilder = new StringBuilder();
        if (request != null) {
            paramsBuilder.append("size=").append(request.size()).append(";");
            paramsBuilder.append("page=").append(request.page()).append(";");
            paramsBuilder.append("layout=").append(request.layout()).append(";");
            paramsBuilder.append("rules=").append(request.rules()).append(";");
        }

        String input = eventIdStr + "|" + configUpdatedStr + "|" + paramsBuilder + "|" + maxParticipantStr;
        return sha256Hex(input);
    }

    private String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            throw new IllegalStateException("Error calculando SHA-256 para exportación de fotochecks", e);
        }
    }
}
