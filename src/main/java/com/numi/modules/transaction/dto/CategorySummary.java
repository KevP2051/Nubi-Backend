package com.numi.modules.transaction.dto;

import com.numi.common.enums.TransactionType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

@Schema(description = "Categoría del movimiento")
public record CategorySummary(
                UUID id,
                String name,
                String icon,
                String color,
                TransactionType type,
                @Schema(description = "Fecha de archivado. Presente solo si la categoría fue archivada tras registrar el movimiento.") java.time.Instant archivedAt) {
}
