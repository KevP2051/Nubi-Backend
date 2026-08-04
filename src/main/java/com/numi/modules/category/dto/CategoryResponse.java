package com.numi.modules.category.dto;

import com.numi.common.enums.TransactionType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

@Schema(description = "Categoría del usuario")
public record CategoryResponse(

        UUID id,

        @Schema(example = "Mercado")
        String name,

        @Schema(example = "shopping-cart", description = "Identificador del set de iconos del cliente")
        String icon,

        @Schema(example = "#4CAF50")
        String color,

        TransactionType type,

        @Schema(description = "Vino de la copia inicial del catálogo. Informativo: no limita nada.")
        boolean systemDefault,

        @Schema(description = "Papel funcional estable, si lo tiene. Hoy solo SAVINGS.", example = "SAVINGS")
        String systemKey,

        @Schema(description = "Orden de presentación")
        Short sortOrder,

        @Schema(description = "Fecha de archivado. Ausente si está activa.")
        Instant archivedAt
) {
}
