package com.numi.modules.savings.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Nueva meta de ahorro")
public record CreateSavingsGoalRequest(

        @Schema(example = "Viaje a Japón")
        @NotBlank(message = "el nombre es obligatorio")
        @Size(max = 100, message = "el nombre no puede superar 100 caracteres")
        String name,

        @Size(max = 255, message = "la descripción no puede superar 255 caracteres")
        String description,

        @Schema(example = "12000000.00")
        @NotNull(message = "el objetivo es obligatorio")
        @Positive(message = "el objetivo debe ser mayor que cero")
        @Digits(integer = 15, fraction = 4, message = "importe fuera de rango")
        BigDecimal targetAmount,

        @Schema(description = "Opcional: no toda meta tiene fecha (un fondo de emergencia)")
        LocalDate targetDate,

        @Schema(example = "plane", defaultValue = "piggy-bank")
        @Size(max = 50, message = "el icono no puede superar 50 caracteres")
        String icon,

        @Schema(example = "#009688", defaultValue = "#009688")
        @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "debe ser un color hex #RRGGBB")
        String color
) {
}
