package com.numi.modules.template.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Nueva plantilla")
public record CreateTemplateRequest(

        @Schema(example = "Gastos fijos")
        @NotBlank(message = "el nombre es obligatorio")
        @Size(max = 60, message = "el nombre no puede superar 60 caracteres")
        String name,

        @Size(max = 255, message = "la descripción no puede superar 255 caracteres")
        String description,

        @Schema(example = "receipt", defaultValue = "file-text")
        @Size(max = 50, message = "el icono no puede superar 50 caracteres")
        String icon
) {
}
