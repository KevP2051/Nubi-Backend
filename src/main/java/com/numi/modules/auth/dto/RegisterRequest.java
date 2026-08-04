package com.numi.modules.auth.dto;

import com.numi.common.validation.BCryptCompatible;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Datos para crear una cuenta")
public record RegisterRequest(

        @Schema(example = "kevin@numi.app")
        @NotBlank(message = "el email es obligatorio")
        @Email(message = "el email no tiene un formato válido")
        @Size(max = 255, message = "el email no puede superar 255 caracteres")
        String email,

        @Schema(example = "unaClaveSegura123", minLength = 8)
        @NotBlank(message = "la contraseña es obligatoria")
        @Size(min = 8, message = "la contraseña debe tener al menos 8 caracteres")
        @BCryptCompatible
        String password,

        @Schema(example = "Kevin Poveda")
        @NotBlank(message = "el nombre es obligatorio")
        @Size(max = 120, message = "el nombre no puede superar 120 caracteres")
        String fullName
) {
}
