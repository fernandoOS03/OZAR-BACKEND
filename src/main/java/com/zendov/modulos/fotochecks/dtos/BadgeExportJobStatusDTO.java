package com.zendov.modulos.fotochecks.dtos;

import com.zendov.modulos.fotochecks.enums.BadgeExportJobStatus;

import java.time.Instant;
import java.util.UUID;

public record BadgeExportJobStatusDTO(
        UUID jobId,
        UUID eventId,
        BadgeExportJobStatus status,
        int totalParticipants,
        int processedParticipants,
        String downloadUrl,
        String errorMessage,
        Instant createdAt,
        Instant completedAt
) {}
