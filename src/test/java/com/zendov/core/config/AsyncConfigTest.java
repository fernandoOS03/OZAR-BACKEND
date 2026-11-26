package com.zendov.core.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

import static org.junit.jupiter.api.Assertions.*;

class AsyncConfigTest {

    @Test
    @DisplayName("notificacionesExecutor configura pool acotado de 2 core, 4 max, 500 cola y CallerRunsPolicy (M-03)")
    void testNotificacionesExecutorConfiguration() {
        AsyncConfig config = new AsyncConfig();
        ThreadPoolTaskExecutor executor = config.notificacionesExecutor();

        assertNotNull(executor);
        assertEquals(2, executor.getCorePoolSize(), "Core pool size debe ser 2");
        assertEquals(4, executor.getMaxPoolSize(), "Max pool size debe ser 4");
        assertEquals(500, executor.getQueueCapacity(), "Queue capacity debe ser 500");
        assertTrue(executor.getThreadPoolExecutor().getRejectedExecutionHandler() instanceof ThreadPoolExecutor.CallerRunsPolicy,
                "RejectedExecutionHandler debe ser CallerRunsPolicy");
        assertEquals("notif-exec-", executor.getThreadNamePrefix(), "Thread name prefix debe ser notif-exec-");

        executor.destroy();
    }

    @Test
    @DisplayName("badgeExportExecutor configura pool dedicado de 1 core, 2 max, 20 cola y AbortPolicy (P-09)")
    void testBadgeExportExecutorConfiguration() {
        AsyncConfig config = new AsyncConfig();
        ThreadPoolTaskExecutor executor = config.badgeExportExecutor();

        assertNotNull(executor);
        assertEquals(1, executor.getCorePoolSize(), "Core pool size debe ser 1");
        assertEquals(2, executor.getMaxPoolSize(), "Max pool size debe ser 2");
        assertEquals(20, executor.getQueueCapacity(), "Queue capacity debe ser 20");
        assertTrue(executor.getThreadPoolExecutor().getRejectedExecutionHandler() instanceof ThreadPoolExecutor.AbortPolicy,
                "RejectedExecutionHandler debe ser AbortPolicy");
        assertEquals("badge-export-", executor.getThreadNamePrefix(), "Thread name prefix debe ser badge-export-");

        executor.destroy();
    }
}