package com.zendov.modulos.fotochecks.services;

import com.zendov.modulos.fotochecks.dtos.BadgeConfigDTO;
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
 * Combina determinísticamente evento, configuración, logo efectivo, nombre del evento, parámetros de
 * exportación y snapshots completos de participantes (incluyendo grupo, hotel y habitación).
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

        String input = eventIdStr + "|" + configUpdatedStr + "|" + serializeRequest(request) + "|" + maxParticipantStr;
        return sha256Hex(input);
    }

    public String calculateContentHash(
            UUID eventId,
            Instant configUpdatedAt,
            BadgeConfigDTO config,
            String effectiveLogoUrl,
            String eventName,
            BadgeExportRequestDTO request,
            List<BadgeParticipantQueryService.BadgeParticipantSnapshot> participants
    ) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            updateDigest(digest, eventId != null ? eventId.toString() : "null");
            updateDigest(digest, configUpdatedAt != null ? configUpdatedAt.toString() : "epoch");
            updateDigest(digest, config != null ? config.toString() : "no-config");
            updateDigest(digest, effectiveLogoUrl != null ? effectiveLogoUrl : "");
            updateDigest(digest, eventName != null ? eventName : "");
            updateDigest(digest, serializeRequest(request));

            if (participants != null) {
                updateDigest(digest, String.valueOf(participants.size()));
                for (BadgeParticipantQueryService.BadgeParticipantSnapshot p : participants) {
                    updateDigest(digest, p.participantId() != null ? p.participantId().toString() : "");
                    updateDigest(digest, p.groupName() != null ? p.groupName() : "");
                    updateDigest(digest, p.hotelName() != null ? p.hotelName() : "");
                    updateDigest(digest, p.roomNumber() != null ? p.roomNumber() : "");
                    updateDigest(digest, p.dynamicAnswers() != null ? p.dynamicAnswers().toString() : "{}");
                }
            } else {
                updateDigest(digest, "0");
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (Exception e) {
            throw new IllegalStateException("Error calculando SHA-256 para exportación de fotochecks", e);
        }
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

    private String serializeRequest(BadgeExportRequestDTO request) {
        StringBuilder paramsBuilder = new StringBuilder();
        if (request != null) {
            paramsBuilder.append("all=").append(request.all()).append(";");
            paramsBuilder.append("groupId=").append(request.groupId()).append(";");
            paramsBuilder.append("variantId=").append(request.variantId()).append(";");
            paramsBuilder.append("allVariants=").append(request.allVariants()).append(";");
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
        return paramsBuilder.toString();
    }

    private void updateDigest(MessageDigest digest, String part) {
        digest.update(part.getBytes(StandardCharsets.UTF_8));
        digest.update((byte) '|');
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
