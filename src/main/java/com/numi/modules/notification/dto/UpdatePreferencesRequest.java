package com.numi.modules.notification.dto;

import com.numi.modules.notification.entity.NotificationType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.util.Map;

@Schema(description = "Activar o desactivar tipos de notificación")
public record UpdatePreferencesRequest(

        @Schema(description = "Tipo -> activado. Los tipos no incluidos no se tocan.")
        @NotNull(message = "las preferencias son obligatorias")
        Map<NotificationType, Boolean> preferences
) {
}
