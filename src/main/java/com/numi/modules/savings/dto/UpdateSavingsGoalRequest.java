package com.numi.modules.savings.dto;

import com.numi.modules.savings.entity.GoalStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Meta actualizada")
public record UpdateSavingsGoalRequest(

        @NotBlank(message = "el nombre es obligatorio")
        @Size(max = 100, message = "el nombre no puede superar 100 caracteres")
        String name,

        @Size(max = 255, message = "la descripción no puede superar 255 caracteres")
        String description,

        @NotNull(message = "el objetivo es obligatorio")
        @Positive(message = "el objetivo debe ser mayor que cero")
        @Digits(integer = 15, fraction = 4, message = "importe fuera de rango")
        BigDecimal targetAmount,

        LocalDate targetDate,

        @Size(max = 50, message = "el icono no puede superar 50 caracteres")
        String icon,

        @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "debe ser un color hex #RRGGBB")
        String color,

        @Schema(description = "ACTIVE o CANCELLED. COMPLETED lo marca el sistema al alcanzar el objetivo.")
        @NotNull(message = "el estado es obligatorio")
        GoalStatus status
) {
}
