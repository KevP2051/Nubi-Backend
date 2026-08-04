package com.numi.modules.user.dto;

import com.numi.common.validation.ValidCurrency;
import com.numi.common.validation.ValidTimeZone;
import com.numi.modules.user.entity.Theme;
import com.numi.modules.user.entity.WeekStartDay;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

@Schema(description = "Nueva configuración completa")
public record UpdatePreferencesRequest(

                @Schema(example = "COP") @NotBlank(message = "la divisa es obligatoria") @ValidCurrency String currency,

                @Schema(example = "es-CO") @NotBlank(message = "el locale es obligatorio") @Pattern(regexp = "^[a-z]{2}(-[A-Z]{2})?$", message = "debe tener formato BCP-47 (ej: es, es-CO)") String locale,

                @Schema(example = "America/Bogota", description = "Decide qué significa 'hoy' y 'esta semana' en dashboard y reports") @NotBlank(message = "la zona horaria es obligatoria") @ValidTimeZone String timezone,

                @NotNull(message = "el primer día de la semana es obligatorio") WeekStartDay weekStartDay,

                @Schema(example = "1", description = "1 = mes natural. 15 = ciclo de quincena a quincena.") @NotNull(message = "el día de inicio de mes es obligatorio") @Min(value = 1, message = "debe estar entre 1 y 28") @Max(value = 28, message = "debe estar entre 1 y 28 (febrero no tiene día 29 todos los años)") Short monthStartDay,

                @NotNull(message = "el tema es obligatorio") Theme theme) {
}
