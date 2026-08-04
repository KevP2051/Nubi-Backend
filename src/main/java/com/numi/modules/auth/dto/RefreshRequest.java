package com.numi.modules.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

@Schema(description = "Petición de renovación de acceso")
public record RefreshRequest(

        @Schema(description = "El refresh token recibido en el último login o refresh")
        @NotBlank(message = "el refresh token es obligatorio")
        String refreshToken
) {
}
