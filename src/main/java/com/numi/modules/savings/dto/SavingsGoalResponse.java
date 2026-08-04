package com.numi.modules.savings.dto;

import com.numi.modules.savings.entity.GoalStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Schema(description = "Meta de ahorro con su progreso")
public record SavingsGoalResponse(

        UUID id,
        @Schema(example = "Viaje a Japón") String name,
        String description,

        @Schema(example = "12000000.00") BigDecimal targetAmount,

        @Schema(example = "4500000.00", description = "Acumulado. Se calcula desde las contribuciones, no se almacena.")
        BigDecimal currentAmount,

        @Schema(example = "7500000.00", description = "Lo que falta. Cero si ya se alcanzó (nunca negativo).")
        BigDecimal remainingAmount,

        @Schema(example = "37.50", description = "Porcentaje logrado. Puede superar 100.")
        BigDecimal progressPercent,

        @Schema(description = "Null si la meta no tiene fecha") LocalDate targetDate,

        @Schema(description = "Días hasta la fecha objetivo. Negativo si ya pasó. Null si no hay fecha.")
        Long daysRemaining,

        @Schema(description = "Cuánto habría que apartar al mes para llegar a tiempo. Null si no hay fecha o ya se logró.")
        BigDecimal requiredMonthlyContribution,

        String icon,
        String color,
        GoalStatus status,
        Instant completedAt,

        Instant createdAt,
        Instant updatedAt
) {
}
