package com.numi.modules.transaction.dto;

import com.numi.common.enums.TransactionSource;
import com.numi.common.enums.TransactionType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Schema(description = "Movimiento financiero")
public record TransactionResponse(

        UUID id,

        @Schema(description = "Lo determina la categoría; no se envía al crear.")
        TransactionType type,

        @Schema(example = "45000.0000", description = "Siempre positivo. El signo lo da 'type'.")
        BigDecimal amount,

        @Schema(example = "COP", description = "Divisa vigente al registrar el movimiento")
        String currency,

        @Schema(example = "2026-07-15", description = "Día del movimiento, distinto de createdAt")
        LocalDate transactionDate,

        @Schema(example = "Mercado de la semana")
        String description,

        String notes,

        CategorySummary category,

        @Schema(description = "Quién lo originó: MANUAL, RECURRING, TEMPLATE, IMPORT o AI")
        TransactionSource source,

        @Schema(description = "Id de la regla, plantilla o draft que lo generó. Null si es manual.")
        UUID sourceReferenceId,

        @Schema(description = "Cuándo se registró en Numi")
        Instant createdAt,

        Instant updatedAt
) {
}
