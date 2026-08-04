package com.numi.modules.transaction.repository;

import java.math.BigDecimal;

/**
 * Totales agregados de un conjunto de transacciones, calculados por Postgres.
 * <p>
 * La suma la hace la base de datos, no Java: traerse 5.000 movimientos para
 * sumarlos en memoria funcionaría en desarrollo y se caería con un usuario real.
 *
 * @param totalIncome  suma de ingresos (positiva)
 * @param totalExpense suma de gastos (positiva, sin signo)
 * @param count        número de movimientos
 */
public record TransactionTotals(BigDecimal totalIncome, BigDecimal totalExpense, long count) {

    /** Ingresos menos gastos. Negativo si se gastó más de lo que entró. */
    public BigDecimal net() {
        return totalIncome.subtract(totalExpense);
    }
}
