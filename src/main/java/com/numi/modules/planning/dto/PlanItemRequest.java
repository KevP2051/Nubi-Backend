package com.numi.modules.planning.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

@Schema(description = "Línea del plan")
public record PlanItemRequest(

                @NotNull(message = "la categoría es obligatoria") UUID categoryId,

                @Schema(example = "800000.00") @NotNull(message = "el importe esperado es obligatorio") @Positive(message = "el importe debe ser mayor que cero") @Digits(integer = 15, fraction = 4, message = "importe fuera de rango") BigDecimal expectedAmount,

                @Size(max = 255, message = "la descripción no puede superar 255 caracteres") String description) {
}
