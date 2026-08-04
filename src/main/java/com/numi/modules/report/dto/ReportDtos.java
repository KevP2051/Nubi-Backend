package com.numi.modules.report.dto;

import com.numi.common.enums.TransactionType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class ReportDtos {

        private ReportDtos() {
        }

        @Schema(description = "Reparto por categoría de un período")
        public record CategoryBreakdown(
                        LocalDate from,
                        LocalDate to,
                        TransactionType type,
                        @Schema(example = "1850000.00") BigDecimal total,
                        List<CategorySlice> categories) {
        }

        @Schema(description = "Una porción del reparto")
        public record CategorySlice(
                        UUID categoryId,
                        String name,
                        String icon,
                        String color,
                        BigDecimal total,
                        @Schema(example = "23.40") BigDecimal percent,
                        long transactionCount,
                        @Schema(example = "45000.00", description = "Importe medio por movimiento") BigDecimal average) {
        }

        @Schema(description = "Evolución del balance a lo largo del tiempo")
        public record BalanceEvolution(
                        LocalDate from,
                        LocalDate to,
                        Granularity granularity,
                        @Schema(description = "Balance al inicio del rango. La curva parte de aquí, no de cero.") BigDecimal openingBalance,
                        List<BalancePoint> points) {
        }

        @Schema(description = "Un punto de la evolución")
        public record BalancePoint(
                        @Schema(description = "Inicio del intervalo") LocalDate date,
                        BigDecimal income,
                        BigDecimal expense,
                        @Schema(description = "income - expense del intervalo") BigDecimal net,
                        @Schema(description = "Balance acumulado al cierre del intervalo") BigDecimal balance,
                        long transactionCount) {
        }

        @Schema(description = "Comparación entre meses")
        public record MonthlyComparison(
                        List<MonthSummary> months,
                        @Schema(description = "Medias del período analizado") Averages averages) {
        }

        @Schema(description = "Un mes")
        public record MonthSummary(
                        int year,
                        int month,
                        @Schema(example = "2026-07") String label,
                        BigDecimal income,
                        BigDecimal expense,
                        BigDecimal net,
                        long transactionCount) {
        }

        @Schema(description = "Medias del período")
        public record Averages(
                        BigDecimal income,
                        BigDecimal expense,
                        BigDecimal net,
                        @Schema(example = "34.20", description = "Qué % de lo que ingresas te queda. Negativo si gastas de más.") BigDecimal savingsRate) {
        }

        @Schema(description = "Tendencia de una serie")
        public record Trend(
                        TransactionType type,
                        Granularity granularity,
                        List<TrendPoint> points,
                        @Schema(description = "Media del período") BigDecimal average,
                        @Schema(example = "RISING", description = "RISING, FALLING o STABLE. Compara la media de la primera mitad con la de la segunda.") String direction,
                        @Schema(example = "12.50", description = "Variación entre ambas mitades. Null si no hay datos suficientes.") BigDecimal changePercent) {
        }

        @Schema(description = "Un punto de la tendencia")
        public record TrendPoint(
                        LocalDate date,
                        @Schema(example = "2026-07") String label,
                        BigDecimal amount) {
        }
}
