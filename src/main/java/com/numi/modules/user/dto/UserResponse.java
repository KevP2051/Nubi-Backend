package com.numi.modules.user.dto;

import com.numi.modules.user.entity.UserStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

@Schema(description = "Perfil del usuario autenticado")
public record UserResponse(

                UUID id,

                @Schema(example = "kevin@numi.app") String email,

                @Schema(example = "Kevin Poveda") String fullName,

                UserStatus status,

                @Schema(description = "Alta de la cuenta") Instant createdAt,

                @Schema(description = "Último inicio de sesión. Null si nunca ha entrado desde el registro.") Instant lastLoginAt) {
}
