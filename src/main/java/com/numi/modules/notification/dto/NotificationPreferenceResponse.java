package com.numi.modules.notification.dto;

import com.numi.modules.notification.entity.NotificationType;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Preferencia de un tipo de notificación")
public record NotificationPreferenceResponse(
        NotificationType type,
        @Schema(description = "Nombre legible del tipo") String label,
        boolean enabled
) {
}
