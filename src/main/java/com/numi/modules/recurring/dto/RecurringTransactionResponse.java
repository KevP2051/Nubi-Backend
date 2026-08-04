package com.numi.modules.recurring.dto;

import com.numi.common.enums.Frequency;
import com.numi.common.enums.TransactionType;
import com.numi.modules.transaction.dto.CategorySummary;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Schema(description = "Regla de movimiento recurrente")
public record RecurringTransactionResponse(

        UUID id,
        TransactionType type,
        @Schema(example = "45000.00") BigDecimal amount,
        @Schema(example = "Netflix") String description,
        String notes,
        CategorySummary category,

        Frequency frequency,
        @Schema(example = "1", description = "Multiplicador: MONTHLY con 2 = cada dos meses")
        Short intervalCount,

        LocalDate startDate,
        @Schema(description = "Null = indefinida") LocalDate endDate,
        @Schema(description = "Null = sin tope") Integer maxOccurrences,
        Integer occurrencesCreated,

        @Schema(description = "Cuándo toca la siguiente. Null si la regla se agotó.")
        LocalDate nextOccurrenceDate,

        LocalDate lastGeneratedDate,

        @Schema(description = "true: crea la transacción confirmada. false: deja una ocurrencia PENDING que confirmas tú.")
        boolean autoPost,

        boolean active,

        Instant createdAt,
        Instant updatedAt
) {
}
