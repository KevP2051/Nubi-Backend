package com.numi.modules.budget.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;


@Schema(description = "Estado actual del presupuesto")
public record BudgetTrackingResponse(

        @Schema(example = "2026") int year,
        @Schema(example = "7") int month,

        @Schema(description = "Primer día del período")
        LocalDate periodStart,

        @Schema(description = "Último día del período")
        LocalDate periodEnd,

        @Schema(description = "Días transcurridos del período. Útil para saber si el ritmo de gasto es sostenible.")
        int daysElapsed,

        @Schema(description = "Días totales del período")
        int daysInPeriod,

        @Schema(description = "Seguimiento del tope general. Null si el presupuesto no tiene tope general.")
        OverallTracking overall,

        @Schema(description = "Seguimiento de cada categoría con límite")
        List<CategoryTracking> categories,

        @Schema(description = "Gasto en categorías SIN límite definido. No cuenta para ningún estado.")
        BigDecimal unbudgetedSpending
) {

    @Schema(description = "Consumo del tope general")
    public record OverallTracking(
            @Schema(example = "2000000.00") BigDecimal limitAmount,
            @Schema(example = "1450000.00", description = "Gasto TOTAL del mes, tenga o no límite por categoría")
            BigDecimal spent,
            @Schema(example = "300000.00", description = COMMITTED_DOC)
            BigDecimal committed,
            @Schema(example = "550000.00", description = "Negativo si se pasó del tope")
            BigDecimal remaining,
            @Schema(example = "72.50") BigDecimal usedPercent,
            BudgetStatus status
    ) {
    }

    @Schema(description = "Consumo de una categoría")
    public record CategoryTracking(
            UUID categoryId,
            String categoryName,
            String categoryIcon,
            String categoryColor,
            @Schema(example = "500000.00") BigDecimal limitAmount,
            @Schema(example = "480000.00") BigDecimal spent,
            @Schema(example = "20000.00", description = COMMITTED_DOC)
            BigDecimal committed,
            @Schema(example = "20000.00", description = "Negativo si se pasó")
            BigDecimal remaining,
            @Schema(example = "96.00") BigDecimal usedPercent,
            @Schema(example = "12", description = "Movimientos que componen el gasto")
            long transactionCount,
            BudgetStatus status,
            Short alertThresholdPercent
    ) {
    }

    private static final String COMMITTED_DOC = """
            Gasto recurrente que todavía vencerá este período y aún no se ha \
            registrado. Es dinero decidido pero no gastado.

            Deliberadamente NO entra en `spent` ni en `status`: mezclar "ya pasó" \
            con "va a pasar" haría que un presupuesto se marcara EXCEDIDO por \
            plata que sigue en la cuenta y que el usuario todavía puede cancelar. \
            Va aparte para que se vea cuánto queda realmente libre.""";
}
