package com.numi.modules.transaction.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Schema(description = "Movimiento actualizado")
public record UpdateTransactionRequest(

                @NotNull(message = "la categoría es obligatoria") UUID categoryId,

                @NotNull(message = "el importe es obligatorio") @Positive(message = "el importe debe ser mayor que cero") @Digits(integer = 15, fraction = 4, message = "importe fuera de rango (máx. 15 enteros y 4 decimales)") BigDecimal amount,

                @NotNull(message = "la fecha es obligatoria") LocalDate transactionDate,

                @NotBlank(message = "la descripción es obligatoria") @Size(max = 255, message = "la descripción no puede superar 255 caracteres") String description,

                @Size(max = 2000, message = "las notas no pueden superar 2000 caracteres") String notes) {
}
