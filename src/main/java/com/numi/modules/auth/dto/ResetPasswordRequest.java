package com.numi.modules.auth.dto;

import com.numi.common.validation.BCryptCompatible;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "Establece una contraseña nueva con el código de 6 dígitos del email")
public record ResetPasswordRequest(

        @Schema(description = "El mismo email con el que se pidió el código", example = "kevin@numi.app")
        @NotBlank(message = "el email es obligatorio")
        @Email(message = "el email no tiene un formato válido")
        String email,

        @Schema(description = "Código de 6 dígitos recibido por email. Un solo uso, 10 minutos de vida y 5 intentos.",
                example = "246813")
        @NotBlank(message = "el código es obligatorio")
        @Pattern(regexp = "\\d{6}", message = "el código debe tener 6 dígitos")
        String code,

        @Schema(minLength = 8)
        @NotBlank(message = "la nueva contraseña es obligatoria")
        @Size(min = 8, message = "la contraseña debe tener al menos 8 caracteres")
        @BCryptCompatible
        String newPassword
) {
}
