package com.numi.modules.category.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// Sin campo type: cambiarlo invalidaría los movimientos ya clasificados.
@Schema(description = "Campos editables de una categoría")
public record UpdateCategoryRequest(

        @Schema(example = "Plaza de mercado")
        @NotBlank(message = "el nombre es obligatorio")
        @Size(max = 60, message = "el nombre no puede superar 60 caracteres")
        String name,

        @Schema(example = "shopping-basket")
        @NotBlank(message = "el icono es obligatorio")
        @Size(max = 50, message = "el icono no puede superar 50 caracteres")
        String icon,

        @Schema(example = "#4CAF50")
        @NotBlank(message = "el color es obligatorio")
        @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "debe ser un color hex #RRGGBB (ej: #4CAF50)")
        String color
) {
}
