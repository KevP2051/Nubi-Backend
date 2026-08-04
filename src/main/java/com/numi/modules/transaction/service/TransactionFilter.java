package com.numi.modules.transaction.service;

import com.numi.common.enums.TransactionSource;
import com.numi.common.enums.TransactionType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Criterios de búsqueda. Cualquier campo null significa "sin filtrar".
 *
 * @param from       desde (inclusive)
 * @param to         hasta (inclusive)
 * @param type       INCOME o EXPENSE
 * @param categoryId una categoría concreta
 * @param minAmount  importe mínimo
 * @param maxAmount  importe máximo
 * @param source     origen del movimiento
 * @param search     texto libre en la descripción, insensible a mayúsculas
 */
public record TransactionFilter(
        LocalDate from,
        LocalDate to,
        TransactionType type,
        UUID categoryId,
        BigDecimal minAmount,
        BigDecimal maxAmount,
        TransactionSource source,
        String search) {
    public TransactionFilter {
        if (search != null && search.isBlank()) {
            search = null;
        }
    }
}
