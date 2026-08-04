package com.numi.modules.budget.dto;

public enum BudgetStatus {

    OK,

    WARNING,

    EXCEEDED;

    /**
     * @param spent     gasto acumulado
     * @param limit     tope
     * @param threshold porcentaje a partir del cual avisar
     */
    public static BudgetStatus of(java.math.BigDecimal spent, java.math.BigDecimal limit, short threshold) {
        if (limit == null || limit.signum() == 0) {
            return OK;
        }
        if (spent.compareTo(limit) >= 0) {
            return EXCEEDED;
        }
        java.math.BigDecimal thresholdAmount = limit
                .multiply(java.math.BigDecimal.valueOf(threshold))
                .divide(java.math.BigDecimal.valueOf(100), 4, java.math.RoundingMode.HALF_UP);

        return spent.compareTo(thresholdAmount) >= 0 ? WARNING : OK;
    }
}
