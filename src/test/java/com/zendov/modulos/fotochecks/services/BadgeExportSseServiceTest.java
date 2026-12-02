package com.zendov.modulos.fotochecks.services;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class BadgeExportSseServiceTest {

    private final BadgeExportSseService sseService = new BadgeExportSseService();

    @Test
    @DisplayName("subscribe registra SseEmitter y emitProgress/emitComplete/emitError operan sin excepción")
    void testSubscribeEmitAndCompleteLifecycle() {
        UUID jobId = UUID.randomUUID();
        SseEmitter emitter = sseService.subscribe(jobId);
        assertThat(emitter).isNotNull();

        assertThatCode(() -> sseService.emitProgress(jobId, 5, 10)).doesNotThrowAnyException();
        assertThatCode(() -> sseService.emitComplete(jobId, "https://r2.ozar.com/badges.pdf"))
                .doesNotThrowAnyException();
        // Llamadas posteriores sin suscriptores también son seguras
        assertThatCode(() -> sseService.emitProgress(jobId, 10, 10)).doesNotThrowAnyException();
        assertThatCode(() -> sseService.emitComplete(jobId, "https://r2.ozar.com/badges.pdf"))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("removeEmitter limpia el suscriptor e emitError captura IllegalStateException de emitters ya cerrados")
    void testRemoveEmitterAndCompletedEmitterErrorHandling() {
        UUID jobId1 = UUID.randomUUID();
        SseEmitter removed = sseService.subscribe(jobId1);
        sseService.removeEmitter(jobId1, removed);
        assertThatCode(() -> sseService.emitProgress(jobId1, 1, 2)).doesNotThrowAnyException();

        UUID jobId2 = UUID.randomUUID();
        SseEmitter alreadyCompleted = sseService.subscribe(jobId2);
        alreadyCompleted.complete();

        assertThatCode(() -> sseService.emitError(jobId2, "Fallo controlado"))
                .doesNotThrowAnyException();

        UUID jobId3 = UUID.randomUUID();
        SseEmitter alreadyCompletedComplete = sseService.subscribe(jobId3);
        alreadyCompletedComplete.complete();

        assertThatCode(() -> sseService.emitComplete(jobId3, null))
                .doesNotThrowAnyException();
    }
}
