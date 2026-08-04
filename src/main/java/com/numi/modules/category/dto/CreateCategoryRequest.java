package com.numi.modules.category.dto;

import com.numi.common.enums.TransactionType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "Nueva categoría")
public record CreateCategoryRequest(

        @Schema(example = "Mascotas")
        @NotBlank(message = "el nombre es obligatorio")
        @Size(max = 60, message = "el nombre no puede superar 60 caracteres")
        String name,

        @Schema(example = "paw")
        @NotBlank(message = "el icono es obligatorio")
        @Size(max = 50, message = "el icono no puede superar 50 caracteres")
        String icon,

        @Schema(example = "#8BC34A", description = "Hex #RRGGBB. Se normaliza a mayúsculas.")
        @NotBlank(message = "el color es obligatorio")
        @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "debe ser un color hex #RRGGBB (ej: #4CAF50)")
        String color,

        @Schema(description = "No se puede cambiar después: invalidaría los movimientos ya clasificados con ella.")
        @NotNull(message = "el tipo es obligatorio")
        TransactionType type
) {
}
