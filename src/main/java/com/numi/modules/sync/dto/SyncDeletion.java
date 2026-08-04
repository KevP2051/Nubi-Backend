package com.numi.modules.sync.dto;

import com.numi.common.sync.SyncEntityType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

@Schema(description = "Entidad que ya no existe en el servidor")
public record SyncDeletion(

        @Schema(description = "Qué se borró", example = "TRANSACTION")
        SyncEntityType entityType,

        UUID id,

        Instant deletedAt
) {
}
