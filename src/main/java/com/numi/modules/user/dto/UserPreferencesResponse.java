package com.numi.modules.user.dto;

import com.numi.modules.user.entity.Theme;
import com.numi.modules.user.entity.WeekStartDay;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Configuración del usuario")
public record UserPreferencesResponse(

        @Schema(example = "COP")
        String currency,

        @Schema(example = "es-CO")
        String locale,

        @Schema(example = "America/Bogota")
        String timezone,

        WeekStartDay weekStartDay,

        @Schema(description = "Día en que arranca el ciclo mensual", example = "1")
        Short monthStartDay,

        Theme theme
) {
}
