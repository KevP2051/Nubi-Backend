package com.numi.modules.notification.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Contador de la campana")
public record UnreadCountResponse(@Schema(example = "3") long unread) {
}
