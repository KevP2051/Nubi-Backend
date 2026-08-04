package com.numi.modules.notification.dto;

import com.numi.modules.notification.entity.NotificationType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Schema(description = "Una notificación")
public record NotificationResponse(
        UUID id,
        NotificationType type,
        @Schema(example = "Presupuesto cerca del límite") String title,
        @Schema(example = "Llevas el 85% de tu límite en Restaurantes") String message,
        @Schema(description = "A qué recurso apunta. Su forma depende del type.")
        Map<String, Object> payload,
        boolean read,
        Instant readAt,
        Instant createdAt
) {
}
