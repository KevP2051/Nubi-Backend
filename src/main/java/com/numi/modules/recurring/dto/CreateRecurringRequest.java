package com.numi.modules.recurring.dto;

import com.numi.common.enums.Frequency;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Schema(description = "Nueva regla recurrente")
public record CreateRecurringRequest(

        @NotNull(message = "la categoría es obligatoria") UUID categoryId,

        @Schema(example = "45000.00") @NotNull(message = "el importe es obligatorio") @Positive(message = "el importe debe ser mayor que cero") @Digits(integer = 15, fraction = 4, message = "importe fuera de rango") BigDecimal amount,

        @Schema(example = "Netflix") @NotBlank(message = "la descripción es obligatoria") @Size(max = 255, message = "la descripción no puede superar 255 caracteres") String description,

        @Size(max = 2000, message = "las notas no pueden superar 2000 caracteres") String notes,

        @NotNull(message = "la frecuencia es obligatoria") Frequency frequency,

        @Schema(example = "1", defaultValue = "1", description = "MONTHLY con 2 = cada dos meses") @Min(value = 1, message = "el intervalo debe estar entre 1 y 100") @Max(value = 100, message = "el intervalo debe estar entre 1 y 100") Short intervalCount,

        @Schema(description = "Primera ocurrencia. Puede estar en el pasado: entonces se generará lo pendiente.") @NotNull(message = "la fecha de inicio es obligatoria") LocalDate startDate,

        @Schema(description = "Fin opcional. Null = indefinida.") LocalDate endDate,

        @Schema(description = "Tope de ocurrencias. Null = sin tope.") @Positive(message = "el máximo de ocurrencias debe ser mayor que cero") Integer maxOccurrences,

        @Schema(defaultValue = "false", description = "false: deja la ocurrencia PENDING para que la confirmes. true: crea la transacción directamente.") Boolean autoPost) {
    public CreateRecurringRequest {
        if (intervalCount == null) {
            intervalCount = 1;
        }
        if (autoPost == null) {
            autoPost = false;
        }
    }
}
