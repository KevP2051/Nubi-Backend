package com.numi.modules.planning.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

@Schema(description = "Nueva planificación mensual")
public record CreateMonthlyPlanRequest(

                @Schema(example = "2026") @NotNull(message = "el año es obligatorio") @Min(value = 1970, message = "año fuera de rango") @Max(value = 2200, message = "año fuera de rango") Integer year,

                @Schema(example = "7") @NotNull(message = "el mes es obligatorio") @Min(value = 1, message = "el mes debe estar entre 1 y 12") @Max(value = 12, message = "el mes debe estar entre 1 y 12") Integer month,

                @Schema(example = "3200000.00", description = "Opcional. En null se toma la suma de las líneas de ingreso.") @PositiveOrZero(message = "no puede ser negativo") @Digits(integer = 15, fraction = 4, message = "importe fuera de rango") BigDecimal expectedIncome,

                @Schema(example = "2000000.00", description = "Opcional. En null se toma la suma de las líneas de gasto.") @PositiveOrZero(message = "no puede ser negativo") @Digits(integer = 15, fraction = 4, message = "importe fuera de rango") BigDecimal expectedExpense,

                @Schema(example = "1000000.00", description = "Opcional. En null se toma lo que sobra: ingreso menos gasto.") @PositiveOrZero(message = "no puede ser negativo") @Digits(integer = 15, fraction = 4, message = "importe fuera de rango") BigDecimal expectedSavings,

                @Schema(description = "Líneas por categoría con las que se arma el plan. Opcional.") @Valid @Size(max = 100, message = "un plan no puede tener más de 100 líneas") List<PlanItemRequest> items,

                @Size(max = 2000, message = "las notas no pueden superar 2000 caracteres") String notes) {
}
