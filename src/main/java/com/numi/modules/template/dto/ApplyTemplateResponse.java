package com.numi.modules.template.dto;

import com.numi.common.enums.TransactionType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Schema(description = "Resultado de aplicar una plantilla")
public record ApplyTemplateResponse(

        @Schema(description = "true si fue una simulación: nada se guardó")
        boolean dryRun,

        ApplyTarget target,
        int year,
        int month,

        @Schema(description = "Lo que se creó, o lo que se crearía en dryRun")
        List<AppliedItem> applied,

        @Schema(description = "Ítems que NO se aplicaron, y por qué")
        List<SkippedItem> skipped,

        BigDecimal totalIncome,
        BigDecimal totalExpense
) {

    @Schema(description = "Un movimiento creado o simulado")
    public record AppliedItem(
            UUID templateItemId,
            @Schema(description = "Id de lo creado. Null en dryRun: aún no existe.")
            UUID createdId,
            UUID categoryId,
            String categoryName,
            TransactionType type,
            BigDecimal amount,
            String description,
            @Schema(description = "Fecha resultante, ya recortada al mes destino")
            LocalDate date
    ) {
    }

    @Schema(description = "Un ítem omitido")
    public record SkippedItem(
            UUID templateItemId,
            String description,
            @Schema(example = "Necesita un importe y no se indicó al aplicar")
            String reason
    ) {
    }
}
