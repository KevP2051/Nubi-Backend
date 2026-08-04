package com.numi.modules.savings.dto;

import com.numi.modules.savings.entity.ContributionType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Aporte o retiro")
public record CreateContributionRequest(

        @NotNull(message = "el tipo es obligatorio") ContributionType type,

        @Schema(example = "500000.00", description = "Siempre positivo. Para retirar, usa type=WITHDRAWAL.") @NotNull(message = "el importe es obligatorio") @Positive(message = "el importe debe ser mayor que cero") @Digits(integer = 15, fraction = 4, message = "importe fuera de rango") BigDecimal amount,

        @NotNull(message = "la fecha es obligatoria") LocalDate contributionDate,

        @Schema(defaultValue = "true", description = """
                true: genera un movimiento real en tu categoría de Ahorro, y el balance baja.
                Es lo que suele querer decirse con "aparté 500k para el viaje".

                false: registra solo el apartado contable, sin tocar el balance. Sirve para
                cargar ahorro que YA tenías antes de usar Numi, sin inventar movimientos.
                """) Boolean createTransaction,

        @Size(max = 2000, message = "las notas no pueden superar 2000 caracteres") String notes) {
    public CreateContributionRequest {
        if (createTransaction == null) {
            createTransaction = true;
        }
    }
}
