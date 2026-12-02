package com.zendov.modulos.fotochecks.services;

import com.zendov.core.security.SafeAssetUrlValidator;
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
    @DisplayName("calculateHash es determinista para mismos parámetros y cambia ante variaciones")
    void testDeterminismoHash() {
        UUID eventId = UUID.randomUUID();
        Instant now = Instant.now();
        Instant maxPart = now.minusSeconds(60);
        PageConfigDTO pageConfig = new PageConfigDTO(PageFormat.A4, PageOrientation.PORTRAIT, BigDecimal.ONE, BigDecimal.ZERO, true);

        BadgeExportRequestDTO req1 = new BadgeExportRequestDTO(null, null, null, null, true, pageConfig);
        BadgeExportRequestDTO req2 = new BadgeExportRequestDTO(null, null, null, null, true, pageConfig);
        BadgeExportRequestDTO req3 = new BadgeExportRequestDTO(null, UUID.randomUUID(), null, null, false, pageConfig);

        String hash1 = hashCalculator.calculateHash(eventId, now, req1, maxPart);
        String hash2 = hashCalculator.calculateHash(eventId, now, req2, maxPart);
        String hash3 = hashCalculator.calculateHash(eventId, now, req3, maxPart);

        assertNotNull(hash1);
        assertEquals(64, hash1.length());
        assertEquals(hash1, hash2);
        assertNotEquals(hash1, hash3);
    }

    @Test
    @DisplayName("calculateContentHash detecta cambios en configuración o nombre del evento")
    void testContentHashSensibleAConfigYNombre() {
        UUID eventId = UUID.randomUUID();
        Instant now = Instant.now();
        BadgeConfigDTO config = BadgeConfigDTO.defaultUniverseConference();
        BadgeExportRequestDTO req = new BadgeExportRequestDTO(null, null, null, null, true, null);

        String h1 = hashCalculator.calculateContentHash(eventId, now, config, "https://cdn/logo.png", "Evento A", req, List.of());
        String h2 = hashCalculator.calculateContentHash(eventId, now, config, "https://cdn/logo.png", "Evento B", req, List.of());

        assertNotEquals(h1, h2);
    }

    @Test
    @DisplayName("BadgeImageCacheUserAgent devuelve bytes cacheados sin re-descargar")
    void testBadgeImageCacheUserAgent() {
        SafeAssetUrlValidator validator = new SafeAssetUrlValidator("https://pub-r2.zendov.com");
        BadgeImageCacheUserAgent agent = new BadgeImageCacheUserAgent(validator);

        String sampleUrl = "https://pub-r2.zendov.com/logos/sample.png";
        byte[] sampleBytes = new byte[]{ 0x1, 0x2, 0x3 };
        agent.precacheImage(sampleUrl, sampleBytes);

        assertArrayEquals(sampleBytes, agent.getBinaryResource(sampleUrl, null));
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
