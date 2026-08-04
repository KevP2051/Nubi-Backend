package com.numi.modules.recurring.dto;

import com.numi.modules.recurring.entity.OccurrenceStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Schema(description = "Una fecha en la que la regla disparó")
public record OccurrenceResponse(

        UUID id,
        UUID recurringTransactionId,

        @Schema(description = "Fecha en que tocaba")
        LocalDate scheduledDate,

        OccurrenceStatus status,

        @Schema(description = "La transacción creada. Null si sigue PENDING o se descartó.")
        UUID transactionId,

        @Schema(description = "Descripción heredada de la regla")
        String description,

        BigDecimal amount
) {
}
