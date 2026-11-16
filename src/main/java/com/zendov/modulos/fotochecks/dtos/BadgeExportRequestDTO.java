package com.zendov.modulos.fotochecks.dtos;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record BadgeExportRequestDTO(
        @Size(max = 5000) List<UUID> participantIds,
        UUID groupId,
        Boolean all,
        @Valid PageConfigDTO pageConfig
) {
    @AssertTrue(message = "Debe especificar participantIds, groupId o all=true, pero no más de un selector")
    public boolean hasExactlyOneSelector() {
        int selectors = participantIds != null && !participantIds.isEmpty() ? 1 : 0;
        selectors += groupId != null ? 1 : 0;
        selectors += Boolean.TRUE.equals(all) ? 1 : 0;
        return selectors == 1;
    }

    public PageConfigDTO effectivePageConfig() {
        if (pageConfig != null) {
            return pageConfig;
        }
        return new PageConfigDTO(
                PageFormat.A4,
                PageOrientation.PORTRAIT,
                BigDecimal.valueOf(0.5),
                BigDecimal.valueOf(0.2),
                true
        );
    }
}
