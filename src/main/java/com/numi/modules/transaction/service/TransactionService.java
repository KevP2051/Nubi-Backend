package com.numi.modules.transaction.service;

import com.numi.common.enums.TransactionSource;
import com.numi.common.enums.TransactionType;
import com.numi.modules.transaction.dto.CreateTransactionRequest;
import com.numi.modules.transaction.dto.UpdateTransactionRequest;
import com.numi.modules.transaction.entity.Transaction;
import com.numi.modules.transaction.repository.CategorySpending;
import com.numi.modules.transaction.repository.TransactionTotals;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

public interface TransactionService {

    Page<Transaction> search(UUID userId, TransactionFilter filter, Pageable pageable);

    /**
     * @throws com.numi.common.exception.ResourceNotFoundException si no existe o
     *                                                             es de otro
     *                                                             usuario
     */
    Transaction get(UUID userId, UUID transactionId);

    Transaction create(UUID userId, CreateTransactionRequest request);

    /**
     * Alta desde otro módulo (recurrencias, plantillas, IA).
     *
     * @param source            quién lo origina; queda registrado en el movimiento
     * @param sourceReferenceId id de la regla, plantilla o draft que lo produjo
     */
    Transaction create(UUID userId, CreateTransactionRequest request,
            TransactionSource source, UUID sourceReferenceId);

    Transaction update(UUID userId, UUID transactionId, UpdateTransactionRequest request);

    void delete(UUID userId, UUID transactionId);

    TransactionTotals totals(UUID userId, LocalDate from, LocalDate to);

    Map<UUID, CategorySpending> spendingByCategory(UUID userId, TransactionType type,
            LocalDate from, LocalDate to);

    BigDecimal totalByType(UUID userId, TransactionType type, LocalDate from, LocalDate to);
}
