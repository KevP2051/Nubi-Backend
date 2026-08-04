package com.numi.modules.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Campos editables del perfil")
public record UpdateUserRequest(

                @Schema(example = "Kevin Poveda") @NotBlank(message = "el nombre es obligatorio") @Size(max = 120, message = "el nombre no puede superar 120 caracteres") String fullName) {
}
