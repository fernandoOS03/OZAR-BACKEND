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
        String variantId,
        Boolean allVariants,
        @Valid PageConfigDTO pageConfig
) {
    public BadgeExportRequestDTO(
            List<UUID> participantIds,
            UUID groupId,
            Boolean all,
            PageConfigDTO pageConfig
    ) {
        this(participantIds, groupId, all, null, null, pageConfig);
    }

    @AssertTrue(message = "Debe especificar exactamente un selector: participantIds, groupId, all=true, variantId o allVariants=true")
    public boolean hasExactlyOneSelector() {
        int selectors = participantIds != null && !participantIds.isEmpty() ? 1 : 0;
        selectors += groupId != null ? 1 : 0;
        selectors += Boolean.TRUE.equals(all) ? 1 : 0;
        selectors += (variantId != null && !variantId.isBlank()) ? 1 : 0;
        selectors += Boolean.TRUE.equals(allVariants) ? 1 : 0;
        return selectors == 1;
    }

    public PageConfigDTO effectivePageConfig() {
        if (pageConfig != null) {
            return pageConfig;
        }
        return new PageConfigDTO(
                PageFormat.A4,
                PageOrientation.PORTRAIT,
                BigDecimal.valueOf(1.0),
                BigDecimal.valueOf(0.5),
                true
        );
    }
}
