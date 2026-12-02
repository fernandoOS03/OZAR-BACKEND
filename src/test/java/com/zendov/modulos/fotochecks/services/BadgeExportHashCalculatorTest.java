package com.zendov.modulos.fotochecks.services;

import com.zendov.modulos.fotochecks.dtos.BadgeConfigDTO;
import com.zendov.modulos.fotochecks.dtos.BadgeExportRequestDTO;
import com.zendov.modulos.fotochecks.dtos.PageConfigDTO;
import com.zendov.modulos.fotochecks.dtos.PageFormat;
import com.zendov.modulos.fotochecks.dtos.PageOrientation;
import com.zendov.modulos.fotochecks.repositories.BadgeParticipantRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Query;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BadgeExportHashCalculatorTest {

    private final BadgeExportHashCalculator hashCalculator = new BadgeExportHashCalculator();

    @Test
    @DisplayName("calculateContentHash es determinista para mismos parámetros y detecta cambios en configuración, request o nombre del evento")
    void testContentHashSensibleAConfigYNombre() {
        UUID eventId = UUID.randomUUID();
        Instant now = Instant.now();
        BadgeConfigDTO config = BadgeConfigDTO.defaultUniverseConference();
        PageConfigDTO pageConfig = new PageConfigDTO(PageFormat.A4, PageOrientation.PORTRAIT, BigDecimal.ONE, BigDecimal.ZERO, true);
        BadgeExportRequestDTO req1 = new BadgeExportRequestDTO(null, null, null, null, true, pageConfig);
        BadgeExportRequestDTO req2 = new BadgeExportRequestDTO(null, null, null, null, true, pageConfig);
        BadgeExportRequestDTO reqDiffGroup = new BadgeExportRequestDTO(null, UUID.randomUUID(), null, null, false, pageConfig);

        String h1 = hashCalculator.calculateContentHash(eventId, now, config, "https://cdn/logo.png", "Evento A", req1, List.of());
        String h1Repeat = hashCalculator.calculateContentHash(eventId, now, config, "https://cdn/logo.png", "Evento A", req2, List.of());
        String h2 = hashCalculator.calculateContentHash(eventId, now, config, "https://cdn/logo.png", "Evento B", req1, List.of());
        String h3 = hashCalculator.calculateContentHash(eventId, now, config, "https://cdn/logo.png", "Evento A", reqDiffGroup, List.of());

        assertNotNull(h1);
        assertEquals(64, h1.length());
        assertEquals(h1, h1Repeat);
        assertNotEquals(h1, h2);
        assertNotEquals(h1, h3);
    }

    @Test
    @DisplayName("BadgeParticipantRepository exige estado_general = 'COMPLETADO' en todas sus consultas nativas")
    void testBadgeParticipantRepositoryExigeEstadoCompletado() {
        List<String> methodNames = List.of(
                "findAllEligible",
                "findEligibleByGroup",
                "findEligibleByIds",
                "findMaxUpdatedAt",
                "findMaxUpdatedAtByGroup",
                "findMaxUpdatedAtByIds"
        );

        int checkedCount = 0;
        for (Method method : BadgeParticipantRepository.class.getDeclaredMethods()) {
            if (methodNames.contains(method.getName())) {
                Query query = method.getAnnotation(Query.class);
                assertNotNull(query, "El método " + method.getName() + " debe tener @Query");
                assertTrue(query.value().contains("p.estado_general = 'COMPLETADO'"),
                        "La consulta de " + method.getName() + " debe filtrar por COMPLETADO");
                checkedCount++;
            }
        }
        assertEquals(methodNames.size(), checkedCount);
    }
}
