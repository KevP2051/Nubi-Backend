package com.numi.modules.recurring.mapper;

import com.numi.modules.recurring.dto.OccurrenceResponse;
import com.numi.modules.recurring.dto.RecurringTransactionResponse;
import com.numi.modules.recurring.entity.RecurringOccurrence;
import com.numi.modules.recurring.entity.RecurringTransaction;
import com.numi.modules.transaction.dto.CategorySummary;
import com.numi.modules.transaction.mapper.TransactionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RecurringMapper {

    private final TransactionMapper transactionMapper;

    public RecurringTransactionResponse toResponse(RecurringTransaction rule) {
        CategorySummary category = transactionMapper.toSummary(rule.getCategory());

        return new RecurringTransactionResponse(
                rule.getId(),
                rule.getType(),
                rule.getAmount(),
                rule.getDescription(),
                rule.getNotes(),
                category,
                rule.getFrequency(),
                rule.getIntervalCount(),
                rule.getStartDate(),
                rule.getEndDate(),
                rule.getMaxOccurrences(),
                rule.getOccurrencesCreated(),
                rule.getNextOccurrenceDate(),
                rule.getLastGeneratedDate(),
                rule.isAutoPost(),
                rule.isActive(),
                rule.getCreatedAt(),
                rule.getUpdatedAt());
    }

    public OccurrenceResponse toResponse(RecurringOccurrence occurrence) {
        RecurringTransaction rule = occurrence.getRecurringTransaction();

        return new OccurrenceResponse(
                occurrence.getId(),
                rule.getId(),
                occurrence.getScheduledDate(),
                occurrence.getStatus(),
                occurrence.getTransaction() != null ? occurrence.getTransaction().getId() : null,
                rule.getDescription(),
                rule.getAmount());
    }
}
