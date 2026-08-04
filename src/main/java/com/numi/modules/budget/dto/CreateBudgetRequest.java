package com.numi.modules.budget.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

@Schema(description = "Nuevo presupuesto mensual")
public record CreateBudgetRequest(

        @Schema(example = "2026")
        @NotNull(message = "el año es obligatorio")
        @Min(value = 1970, message = "año fuera de rango")
        @Max(value = 2200, message = "año fuera de rango")
        Integer year,

        @Schema(example = "7")
        @NotNull(message = "el mes es obligatorio")
        @Min(value = 1, message = "el mes debe estar entre 1 y 12")
        @Max(value = 12, message = "el mes debe estar entre 1 y 12")
        Integer month,

        @Schema(example = "2000000.00", description = "Opcional: se puede presupuestar solo por categorías")
        @Positive(message = "el tope debe ser mayor que cero")
        @Digits(integer = 15, fraction = 4, message = "importe fuera de rango")
        BigDecimal totalLimit,

        @Size(max = 2000, message = "las notas no pueden superar 2000 caracteres")
        String notes
) {
}
