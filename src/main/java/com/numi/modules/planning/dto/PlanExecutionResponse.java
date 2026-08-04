package com.numi.modules.planning.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;

/**
 * Comparación entre lo planificado y lo que realmente pasó.
 * <p>
 * Es lo que hace útil al módulo: un plan que nunca se contrasta con la realidad
 * es un deseo escrito.
 */
@Schema(description = "Plan contra ejecución real del mes")
public record PlanExecutionResponse(

        @Schema(example = "2026") int year,
        @Schema(example = "7") int month,

        @Schema(description = "Ingresos: esperado, real y desviación")
        Comparison income,

        @Schema(description = "Gastos: esperado, real y desviación")
        Comparison expense,

        @Schema(description = "Ahorro esperado contra lo que realmente sobró (ingresos reales - gastos reales)")
        Comparison savings,

        @Schema(description = "Desglose por categoría. Solo aparece si el plan tiene ítems.")
        List<CategoryComparison> byCategory
) {

    /**
     * @param expected  lo planificado
     * @param actual    lo ocurrido
     * @param deviation actual - expected. Su lectura depende del concepto:
     *                  en ingresos, positivo es bueno; en gastos, positivo
     *                  significa que te pasaste.
     * @param achievementPercent actual como % de expected. Null si expected era
     *                           cero: dividir por cero no da "infinito por ciento",
     *                           da que la pregunta no aplica.
     */
    @Schema(description = "Esperado contra real")
    public record Comparison(
            BigDecimal expected,
            BigDecimal actual,
            BigDecimal deviation,
            @Schema(example = "92.50", description = "Null si lo esperado era cero")
            BigDecimal achievementPercent
    ) {
        public static Comparison of(BigDecimal expected, BigDecimal actual) {
            return new Comparison(
                    expected,
                    actual,
                    actual.subtract(expected),
                    percentOf(actual, expected));
        }
    }

    @Schema(description = "Comparación de una categoría")
    public record CategoryComparison(
            UUID categoryId,
            String categoryName,
            String categoryIcon,
            String categoryColor,
            BigDecimal expected,
            BigDecimal actual,
            BigDecimal deviation,
            @Schema(description = "Null si lo esperado era cero")
            BigDecimal achievementPercent
    ) {
    }

    /**
     * @return {@code value} como porcentaje de {@code base}, o null si base es
     *         cero. Escala 2 con HALF_UP: es un indicador para leer, no una
     *         cifra contable.
     */
    public static BigDecimal percentOf(BigDecimal value, BigDecimal base) {
        if (base == null || base.signum() == 0) {
            return null;
        }
        return value.multiply(BigDecimal.valueOf(100))
                .divide(base, 2, RoundingMode.HALF_UP);
    }
}
