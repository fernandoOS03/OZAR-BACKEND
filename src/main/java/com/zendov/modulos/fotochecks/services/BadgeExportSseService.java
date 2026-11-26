package com.zendov.modulos.fotochecks.services;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Servicio para la gestión de Server-Sent Events (SSE) en exportaciones de badges.
 * Permite a los clientes recibir actualizaciones de progreso en tiempo real y la Presigned URL final.
 */
@Slf4j
@Service
public class BadgeExportSseService {

    private static final long SSE_TIMEOUT_MS = 5 * 60 * 1000L; // 5 minutos

    private final Map<UUID, List<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public SseEmitter subscribe(UUID jobId) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        emitters.computeIfAbsent(jobId, k -> new CopyOnWriteArrayList<>()).add(emitter);

        emitter.onCompletion(() -> removeEmitter(jobId, emitter));
        emitter.onTimeout(() -> {
            log.info("SSE timeout alcanzado para jobId={}", jobId);
            emitter.complete();
            removeEmitter(jobId, emitter);
        });
        emitter.onError(e -> {
            log.debug("SSE error en conexión para jobId={}: {}", jobId, e.getMessage());
            removeEmitter(jobId, emitter);
        });

        return emitter;
    }

    public void emitProgress(UUID jobId, int processedCount, int totalCount) {
        List<SseEmitter> jobEmitters = emitters.get(jobId);
        if (jobEmitters == null || jobEmitters.isEmpty()) {
            return;
        }

        int progressPercentage = totalCount > 0
                ? (int) Math.min(100, Math.max(0, Math.round((processedCount * 100.0) / totalCount)))
                : 0;

        Map<String, Object> payload = Map.of(
                "status", "PROCESSING",
                "progressPercentage", progressPercentage,
                "processedCount", processedCount,
                "totalCount", totalCount
        );

        for (SseEmitter emitter : jobEmitters) {
            try {
                emitter.send(SseEmitter.event()
                        .name("PROGRESS")
                        .data(payload));
            } catch (IOException e) {
                removeEmitter(jobId, emitter);
            }
        }
    }

    public void emitComplete(UUID jobId, String downloadUrl) {
        List<SseEmitter> jobEmitters = emitters.remove(jobId);
        if (jobEmitters == null || jobEmitters.isEmpty()) {
            return;
        }

        Map<String, Object> payload = Map.of(
                "status", "DONE",
                "downloadUrl", downloadUrl != null ? downloadUrl : ""
        );

        for (SseEmitter emitter : jobEmitters) {
            try {
                emitter.send(SseEmitter.event()
                        .name("COMPLETE")
                        .data(payload));
                emitter.complete();
            } catch (IOException | IllegalStateException e) {
                log.debug("Error cerrando SSE al completar jobId={}: {}", jobId, e.getMessage());
            }
        }
    }

    public void emitError(UUID jobId, String errorMessage) {
        List<SseEmitter> jobEmitters = emitters.remove(jobId);
        if (jobEmitters == null || jobEmitters.isEmpty()) {
            return;
        }

        Map<String, Object> payload = Map.of(
                "status", "FAILED",
                "errorMessage", errorMessage != null ? errorMessage : "Error al generar documento PDF"
        );

        for (SseEmitter emitter : jobEmitters) {
            try {
                emitter.send(SseEmitter.event()
                        .name("ERROR")
                        .data(payload));
                emitter.complete();
            } catch (IOException | IllegalStateException e) {
                log.debug("Error cerrando SSE tras fallo jobId={}: {}", jobId, e.getMessage());
            }
        }
    }

    public void removeEmitter(UUID jobId, SseEmitter emitter) {
        List<SseEmitter> jobEmitters = emitters.get(jobId);
        if (jobEmitters != null) {
            jobEmitters.remove(emitter);
            if (jobEmitters.isEmpty()) {
                emitters.remove(jobId);
            }
        }
    }
}
