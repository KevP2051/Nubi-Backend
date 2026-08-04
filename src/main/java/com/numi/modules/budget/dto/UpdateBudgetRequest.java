package com.numi.modules.budget.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

@Schema(description = "Presupuesto actualizado")
public record UpdateBudgetRequest(

        @Schema(description = "Null para quitar el tope general")
        @Positive(message = "el tope debe ser mayor que cero")
        @Digits(integer = 15, fraction = 4, message = "importe fuera de rango")
        BigDecimal totalLimit,

        @Size(max = 2000, message = "las notas no pueden superar 2000 caracteres")
        String notes
) {
}
