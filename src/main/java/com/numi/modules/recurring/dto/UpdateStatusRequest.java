package com.numi.modules.recurring.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Pausar o reanudar una regla")
public record UpdateStatusRequest(

        @Schema(description = "false pausa la regla: deja de generar, pero conserva lo ya generado")
        @NotNull(message = "active es obligatorio")
        Boolean active
) {
}
