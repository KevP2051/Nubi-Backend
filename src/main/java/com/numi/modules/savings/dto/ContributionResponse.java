package com.numi.modules.savings.dto;

import com.numi.modules.savings.entity.ContributionType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Schema(description = "Aporte o retiro de una meta")
public record ContributionResponse(

        UUID id,
        UUID goalId,
        ContributionType type,
        @Schema(example = "500000.00", description = "Siempre positivo; el signo lo da el tipo")
        BigDecimal amount,
        LocalDate contributionDate,

        @Schema(description = "La transacción que movió el dinero real. Null si el aporte es solo contable.")
        UUID transactionId,

        String notes,
        Instant createdAt
) {
}
