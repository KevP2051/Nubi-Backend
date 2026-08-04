package com.numi.modules.budget.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.UUID;

@Schema(description = "Límite de una categoría")
public record BudgetCategoryLimitResponse(
        UUID id,
        UUID categoryId,
        @Schema(example = "Restaurantes") String categoryName,
        @Schema(example = "utensils") String categoryIcon,
        @Schema(example = "#FF9800") String categoryColor,
        @Schema(example = "500000.00") BigDecimal limitAmount,
        @Schema(example = "80", description = "% a partir del cual el estado pasa a WARNING")
        Short alertThresholdPercent
) {
}
