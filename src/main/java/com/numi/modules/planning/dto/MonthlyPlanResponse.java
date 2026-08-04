package com.numi.modules.planning.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Schema(description = "Planificación de un mes")
public record MonthlyPlanResponse(

        UUID id,

        @Schema(example = "2026", description = "Año del período")
        int year,

        @Schema(example = "7", description = "Mes del período (1-12)")
        int month,

        @Schema(example = "3200000.00") BigDecimal expectedIncome,
        @Schema(example = "2000000.00") BigDecimal expectedExpense,
        @Schema(example = "1000000.00") BigDecimal expectedSavings,

        @Schema(description = "expectedIncome - expectedExpense. Lo que el plan dice que sobra.")
        BigDecimal projectedBalance,

        String notes,

        List<MonthlyPlanItemResponse> items,

        @Schema(description = "Avisos no bloqueantes. Ej: el ahorro esperado no cabe en lo que sobra.")
        List<String> warnings,

        Instant createdAt,

        @Schema(description = "Cuándo se tocó por última vez. Sustituye al antiguo estado DRAFT/ACTIVE/CLOSED: responde '¿esto sigue siendo el pronóstico que hice?' sin pedirle al usuario que mantenga una etiqueta.")
        Instant updatedAt
) {
}
