package com.numi.modules.transaction.repository;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Gasto acumulado de una categoría en un rango.
 * <p>
 * Lo agrupa y suma Postgres. Es lo que alimenta el seguimiento de presupuesto y,
 * a partir de la fase 7, el desglose del dashboard.
 *
 * @param categoryId la categoría
 * @param total      suma de importes, sin signo
 * @param count      número de movimientos
 */
public record CategorySpending(UUID categoryId, BigDecimal total, long count) {
}
