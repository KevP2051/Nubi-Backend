package com.numi.modules.planning.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

@Schema(description = "Planificación actualizada")
public record UpdateMonthlyPlanRequest(

                @NotNull(message = "el ingreso esperado es obligatorio") @PositiveOrZero(message = "no puede ser negativo") @Digits(integer = 15, fraction = 4, message = "importe fuera de rango") BigDecimal expectedIncome,

                @NotNull(message = "el gasto esperado es obligatorio") @PositiveOrZero(message = "no puede ser negativo") @Digits(integer = 15, fraction = 4, message = "importe fuera de rango") BigDecimal expectedExpense,

                @NotNull(message = "el ahorro esperado es obligatorio") @PositiveOrZero(message = "no puede ser negativo") @Digits(integer = 15, fraction = 4, message = "importe fuera de rango") BigDecimal expectedSavings,

                @Size(max = 2000, message = "las notas no pueden superar 2000 caracteres") String notes) {
}
