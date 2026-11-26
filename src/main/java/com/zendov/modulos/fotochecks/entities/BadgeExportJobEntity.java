package com.zendov.modulos.fotochecks.entities;

import com.zendov.modulos.fotochecks.enums.BadgeExportJobStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "badge_export_jobs", schema = "public")
@Getter
@Setter
@NoArgsConstructor
public class BadgeExportJobEntity {

    @Id
    private UUID id;

    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "tenant_id", nullable = false, length = 100)
    private String tenantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private BadgeExportJobStatus status;

    @Column(name = "total_participants", nullable = false)
    private int totalParticipants;

    @Column(name = "processed_participants", nullable = false)
    private int processedParticipants = 0;

    @Column(name = "download_url", columnDefinition = "TEXT")
    private String downloadUrl;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "completed_at")
    private Instant completedAt;

    public BadgeExportJobEntity(UUID id, UUID eventId, String tenantId, int totalParticipants) {
        this.id = id;
        this.eventId = eventId;
        this.tenantId = tenantId;
        this.totalParticipants = totalParticipants;
        this.status = BadgeExportJobStatus.PENDING;
        this.createdAt = Instant.now();
    }
}
