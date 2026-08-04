package com.numi.modules.budget.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.util.UUID;

@Schema(description = "Límite para una categoría")
public record CategoryLimitRequest(

        @Schema(description = "Debe ser una categoría de GASTO: limitar cuánto ingresas no significa nada")
        @NotNull(message = "la categoría es obligatoria")
        UUID categoryId,

        @Schema(example = "500000.00")
        @NotNull(message = "el límite es obligatorio")
        @Positive(message = "el límite debe ser mayor que cero")
        @Digits(integer = 15, fraction = 4, message = "importe fuera de rango")
        BigDecimal limitAmount,

        @Schema(example = "80", defaultValue = "80")
        @Min(value = 1, message = "el umbral debe estar entre 1 y 100")
        @Max(value = 100, message = "el umbral debe estar entre 1 y 100")
        Short alertThresholdPercent
) {
    public CategoryLimitRequest {
        if (alertThresholdPercent == null) {
            alertThresholdPercent = 80;
        }
    }
}
