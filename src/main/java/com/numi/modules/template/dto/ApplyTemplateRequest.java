package com.numi.modules.template.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

@Schema(description = "Aplicar una plantilla a un mes")
public record ApplyTemplateRequest(

        @Schema(example = "2026")
        @NotNull(message = "el año es obligatorio")
        @Min(value = 1970, message = "año fuera de rango")
        @Max(value = 2200, message = "año fuera de rango")
        Integer year,

        @Schema(example = "8")
        @NotNull(message = "el mes es obligatorio")
        @Min(value = 1, message = "el mes debe estar entre 1 y 12")
        @Max(value = 12, message = "el mes debe estar entre 1 y 12")
        Integer month,

        @Schema(defaultValue = "TRANSACTIONS",
                description = "TRANSACTIONS crea movimientos reales; MONTHLY_PLAN rellena la planificación")
        ApplyTarget target,

        @Schema(description = "Importes para los ítems sin importe fijo, indexados por id de ítem. "
                + "Un ítem sin importe fijo ni entrada aquí se omite.")
        Map<UUID, BigDecimal> amounts,

        @Schema(defaultValue = "false",
                description = "true devuelve exactamente lo que se crearía SIN escribir nada. "
                        + "Es lo que permite confirmar antes de tocar el balance.")
        Boolean dryRun
) {
    public ApplyTemplateRequest {
        if (target == null) {
            target = ApplyTarget.TRANSACTIONS;
        }
        if (dryRun == null) {
            dryRun = false;
        }
        if (amounts == null) {
            amounts = Map.of();
        }
    }
}
