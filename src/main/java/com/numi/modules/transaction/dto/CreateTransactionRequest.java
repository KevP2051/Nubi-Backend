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

@Schema(description = "Nuevo movimiento")
public record CreateTransactionRequest(

                @Schema(description = """
                                Id opcional generado por el cliente (UUID v7). Existe para que la app \
                                pueda registrar movimientos sin conexión: al recuperar red los sube con \
                                el id que ya les dio, y reintentar el envío no duplica nada — si el id ya \
                                existe, el servidor devuelve 200 con el movimiento tal cual está.

                                Si se omite, lo genera el servidor.""", example = "0198b3c1-4a2e-7f00-8b1d-2c3d4e5f6a7b") UUID id,

                @Schema(description = "Determina si el movimiento es ingreso o gasto") @NotNull(message = "la categoría es obligatoria") UUID categoryId,

                @Schema(example = "45000.00", description = "Siempre positivo") @NotNull(message = "el importe es obligatorio") @Positive(message = "el importe debe ser mayor que cero")
                // 15 enteros + 4 decimales = NUMERIC(19,4). Sin esto, un importe con más
                // decimales lo redondearía el driver en silencio, y uno demasiado grande
                // reventaría en Postgres como un 500.
                @Digits(integer = 15, fraction = 4, message = "importe fuera de rango (máx. 15 enteros y 4 decimales)") BigDecimal amount,

                @Schema(example = "2026-07-15", description = "Se permiten fechas futuras, pero no cuentan para el balance actual") @NotNull(message = "la fecha es obligatoria") LocalDate transactionDate,

                @Schema(example = "Mercado de la semana") @NotBlank(message = "la descripción es obligatoria") @Size(max = 255, message = "la descripción no puede superar 255 caracteres") String description,

                @Schema(description = "Notas libres") @Size(max = 2000, message = "las notas no pueden superar 2000 caracteres") String notes) {

        /**
         * Alta interna, sin id de cliente: la usan recurring, template y savings al
         * materializar un movimiento. Esos orígenes viven en el servidor, así que
         * el id lo pone él.
         */
        public CreateTransactionRequest(UUID categoryId, BigDecimal amount, LocalDate transactionDate,
                        String description, String notes) {
                this(null, categoryId, amount, transactionDate, description, notes);
        }
}
