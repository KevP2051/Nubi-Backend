package com.numi.modules.template.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

@Schema(description = "Línea de plantilla")
public record TemplateItemRequest(

                @NotNull(message = "la categoría es obligatoria") UUID categoryId,

                @Schema(description = "Null si el importe varía cada mes: entonces se pedirá al aplicar") @Positive(message = "el importe debe ser mayor que cero") @Digits(integer = 15, fraction = 4, message = "importe fuera de rango") BigDecimal amount,

                @Schema(example = "Netflix") @NotBlank(message = "la descripción es obligatoria") @Size(max = 255, message = "la descripción no puede superar 255 caracteres") String description,

                @Schema(example = "5", description = "Día habitual del mes. Null = día 1.") @Min(value = 1, message = "el día debe estar entre 1 y 31") @Max(value = 31, message = "el día debe estar entre 1 y 31") Short dayOfMonth) {
}
