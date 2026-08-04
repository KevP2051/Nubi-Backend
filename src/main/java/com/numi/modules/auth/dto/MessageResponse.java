package com.numi.modules.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Confirmación simple")
public record MessageResponse(String message) {
}
