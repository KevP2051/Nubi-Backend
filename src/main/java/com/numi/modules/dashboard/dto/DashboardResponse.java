package com.numi.modules.dashboard.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;


@Schema(description = "Resumen financiero completo")
public record DashboardResponse(

        @Schema(description = "Fecha de referencia, en TU zona horaria. Lo que la app considera 'hoy'.")
        LocalDate today,

        @Schema(example = "COP")
        String currency,

        BalanceSummary balance,
        PeriodSummary month,
        WeeklySummary week,

        @Schema(description = "Dónde se va el dinero este mes, de mayor a menor")
        List<CategorySpendingItem> topExpenseCategories,

        @Schema(description = "Progreso del presupuesto del mes. Null si no hay presupuesto definido.")
        BudgetProgress budget,

        @Schema(description = "Metas activas y su progreso")
        List<GoalProgress> savingsGoals,

        @Schema(description = "Gastos recurrentes que vencen pronto")
        List<UpcomingItem> upcoming,

        @Schema(description = "Ocurrencias recurrentes esperando que las confirmes")
        int pendingOccurrences,

        @Schema(description = "Últimos movimientos registrados")
        List<RecentTransaction> recentActivity,

        @Schema(description = "Notificaciones sin leer")
        long unreadNotifications
) {

    @Schema(description = "El dinero que tienes")
    public record BalanceSummary(
            @Schema(example = "4350000.00", description = """
                    Ingresos menos gastos, contando SOLO hasta hoy.

                    Los movimientos con fecha futura existen y se consultan, pero no
                    cuentan aquí: agendar el arriendo del mes que viene no puede
                    descuadrar el dinero que tienes esta tarde.
                    """)
            BigDecimal current,

            @Schema(example = "1200000.00", description = "Movimientos ya agendados con fecha posterior a hoy")
            BigDecimal scheduledFuture,

            @Schema(example = "3150000.00", description = "current + scheduledFuture: cómo quedaría si todo lo agendado ocurre")
            BigDecimal projected
    ) {
    }

    @Schema(description = "Totales de un período con su comparación")
    public record PeriodSummary(
            LocalDate from,
            LocalDate to,
            BigDecimal income,
            BigDecimal expense,
            @Schema(description = "income - expense") BigDecimal net,
            long transactionCount,
            @Schema(description = "Comparación con el período anterior")
            Comparison vsPrevious
    ) {
    }

    @Schema(description = "Semana actual y la anterior")
    public record WeeklySummary(
            LocalDate from,
            LocalDate to,
            BigDecimal income,
            BigDecimal expense,
            BigDecimal net,
            long transactionCount,
            Comparison vsPrevious
    ) {
    }

    /**
     * @param expenseChangePercent variación del gasto. Positivo = gastaste MÁS
     *                             que el período anterior. Null si el anterior
     *                             fue cero: "infinito por ciento más" no informa.
     */
    @Schema(description = "Variación respecto al período anterior")
    public record Comparison(
            BigDecimal previousIncome,
            BigDecimal previousExpense,
            @Schema(example = "12.50", description = "Null si el período anterior fue cero")
            BigDecimal incomeChangePercent,
            @Schema(example = "-8.30", description = "Negativo = gastaste menos. Null si el anterior fue cero.")
            BigDecimal expenseChangePercent
    ) {
    }

    @Schema(description = "Gasto de una categoría")
    public record CategorySpendingItem(
            UUID categoryId,
            String name,
            String icon,
            String color,
            BigDecimal total,
            @Schema(example = "23.40", description = "% sobre el gasto total del mes")
            BigDecimal percentOfTotal,
            long transactionCount
    ) {
    }

    @Schema(description = "Consumo del presupuesto del mes")
    public record BudgetProgress(
            BigDecimal limitAmount,
            BigDecimal spent,
            BigDecimal remaining,
            BigDecimal usedPercent,
            @Schema(example = "WARNING") String status,
            @Schema(description = "Categorías que ya superaron su límite")
            int exceededCategories
    ) {
    }

    @Schema(description = "Progreso de una meta")
    public record GoalProgress(
            UUID goalId,
            String name,
            String icon,
            String color,
            BigDecimal targetAmount,
            BigDecimal currentAmount,
            BigDecimal progressPercent,
            LocalDate targetDate
    ) {
    }

    @Schema(description = "Un movimiento recurrente que vence pronto")
    public record UpcomingItem(
            UUID recurringId,
            String description,
            BigDecimal amount,
            String categoryName,
            String categoryIcon,
            String categoryColor,
            LocalDate nextOccurrenceDate,
            @Schema(example = "3", description = "Días hasta el vencimiento. 0 = hoy.")
            long daysUntil,
            @Schema(description = "true si se creará solo; false si tendrás que confirmarlo")
            boolean autoPost
    ) {
    }

    @Schema(description = "Un movimiento reciente")
    public record RecentTransaction(
            UUID id,
            String description,
            BigDecimal amount,
            @Schema(example = "EXPENSE") String type,
            String categoryName,
            String categoryIcon,
            String categoryColor,
            LocalDate transactionDate
    ) {
    }
}
