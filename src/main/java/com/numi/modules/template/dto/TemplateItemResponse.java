package com.numi.modules.template.dto;

import com.numi.common.enums.TransactionType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.UUID;

@Schema(description = "Línea de la plantilla")
public record TemplateItemResponse(
        UUID id,
        UUID categoryId,
        String categoryName,
        String categoryIcon,
        String categoryColor,
        TransactionType type,
        @Schema(description = "Null si el importe varía cada mes: se pide al aplicar")
        BigDecimal amount,
        String description,
        @Schema(example = "5", description = "Día habitual. Se recorta si el mes destino no lo tiene.")
        Short dayOfMonth,
        Short sortOrder
) {
}
