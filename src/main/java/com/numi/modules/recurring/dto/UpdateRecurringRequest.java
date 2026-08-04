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

@Schema(description = "Regla recurrente actualizada")
public record UpdateRecurringRequest(

        @NotNull(message = "la categoría es obligatoria") UUID categoryId,

        @NotNull(message = "el importe es obligatorio") @Positive(message = "el importe debe ser mayor que cero") @Digits(integer = 15, fraction = 4, message = "importe fuera de rango") BigDecimal amount,

        @NotBlank(message = "la descripción es obligatoria") @Size(max = 255, message = "la descripción no puede superar 255 caracteres") String description,

        @Size(max = 2000, message = "las notas no pueden superar 2000 caracteres") String notes,

        @NotNull(message = "la frecuencia es obligatoria") Frequency frequency,

        @Min(value = 1, message = "el intervalo debe estar entre 1 y 100") @Max(value = 100, message = "el intervalo debe estar entre 1 y 100") Short intervalCount,

        LocalDate endDate,

        @Positive(message = "el máximo de ocurrencias debe ser mayor que cero") Integer maxOccurrences,

        @NotNull(message = "autoPost es obligatorio") Boolean autoPost) {
    public UpdateRecurringRequest {
        if (intervalCount == null) {
            intervalCount = 1;
        }
    }
}
