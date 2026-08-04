package com.numi.modules.transaction.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Totales de un rango de fechas")
public record TransactionSummaryResponse(

                @Schema(description = "Inicio del rango. Null = sin límite inferior.") LocalDate from,

                @Schema(description = "Fin del rango. Null = sin límite superior.") LocalDate to,

                @Schema(example = "3200000.00", description = "Suma de ingresos") BigDecimal totalIncome,

                @Schema(example = "1850000.00", description = "Suma de gastos, sin signo") BigDecimal totalExpense,

                @Schema(example = "1350000.00", description = "Ingresos menos gastos. Negativo si se gastó de más.") BigDecimal net,

                @Schema(example = "42") long transactionCount) {
}
