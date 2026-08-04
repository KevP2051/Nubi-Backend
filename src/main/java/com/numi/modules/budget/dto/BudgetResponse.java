package com.numi.modules.budget.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Schema(description = "Presupuesto de un mes")
public record BudgetResponse(

        UUID id,
        @Schema(example = "2026") int year,
        @Schema(example = "7") int month,

        @Schema(description = "Tope general. Null = solo límites por categoría.")
        BigDecimal totalLimit,

        String notes,

        List<BudgetCategoryLimitResponse> categoryLimits,

        @Schema(description = "Avisos no bloqueantes. Ej: los límites por categoría suman más que el tope general.")
        List<String> warnings,

        Instant createdAt,
        Instant updatedAt
) {
}
