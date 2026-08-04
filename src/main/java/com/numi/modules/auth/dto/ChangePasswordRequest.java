package com.numi.modules.auth.dto;

import com.numi.common.validation.BCryptCompatible;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Cambio de contraseña de un usuario autenticado")
public record ChangePasswordRequest(

        @Schema(description = "La contraseña actual. Se exige aunque haya sesión: evita que alguien con el móvil desbloqueado se apropie de la cuenta.")
        @NotBlank(message = "la contraseña actual es obligatoria")
        String currentPassword,

        @Schema(minLength = 8)
        @NotBlank(message = "la nueva contraseña es obligatoria")
        @Size(min = 8, message = "la contraseña debe tener al menos 8 caracteres")
        @BCryptCompatible
        String newPassword
) {
}
