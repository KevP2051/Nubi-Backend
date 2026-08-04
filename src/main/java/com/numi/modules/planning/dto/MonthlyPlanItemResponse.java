package com.numi.modules.planning.dto;

import com.numi.common.enums.TransactionType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.UUID;

@Schema(description = "Línea del plan por categoría")
public record MonthlyPlanItemResponse(
        UUID id,
        UUID categoryId,
        @Schema(example = "Mercado") String categoryName,
        @Schema(example = "shopping-cart") String categoryIcon,
        @Schema(example = "#4CAF50") String categoryColor,
        TransactionType type,
        @Schema(example = "800000.00") BigDecimal expectedAmount,
        String description
) {
}
