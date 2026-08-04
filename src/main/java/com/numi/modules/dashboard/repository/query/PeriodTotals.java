package com.numi.modules.dashboard.repository.query;

import java.math.BigDecimal;

/**
 * Ingresos, gastos y conteo de un rango. Lo suma Postgres.
 *
 * @param income  suma de ingresos (positiva)
 * @param expense suma de gastos (positiva, sin signo)
 * @param count   número de movimientos
 */
public record PeriodTotals(BigDecimal income, BigDecimal expense, long count) {

    public BigDecimal net() {
        return income.subtract(expense);
    }

    public static PeriodTotals empty() {
        return new PeriodTotals(BigDecimal.ZERO, BigDecimal.ZERO, 0);
    }
}
