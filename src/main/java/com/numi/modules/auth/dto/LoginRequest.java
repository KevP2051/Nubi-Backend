package com.numi.modules.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

@Schema(description = "Credenciales de acceso")
public record LoginRequest(

        @Schema(example = "kevin@numi.app")
        @NotBlank(message = "el email es obligatorio")
        String email,

        @Schema(example = "unaClaveSegura123")
        @NotBlank(message = "la contraseña es obligatoria")
        String password
) {
}
