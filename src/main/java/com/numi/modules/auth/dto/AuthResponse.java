package com.numi.modules.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Tokens emitidos tras autenticarse")
public record AuthResponse(

        @Schema(description = "JWT. Va en 'Authorization: Bearer <token>'.")
        String accessToken,

        @Schema(description = "Token opaco para renovar el acceso. Se invalida al usarlo: guarda siempre el nuevo.")
        String refreshToken,

        @Schema(example = "Bearer")
        String tokenType,

        @Schema(description = "Segundos de vida del access token", example = "900")
        long expiresIn
) {
    public static AuthResponse of(String accessToken, String refreshToken, long expiresInSeconds) {
        return new AuthResponse(accessToken, refreshToken, "Bearer", expiresInSeconds);
    }
}
