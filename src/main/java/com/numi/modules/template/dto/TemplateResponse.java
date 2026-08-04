package com.numi.modules.template.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Schema(description = "Plantilla reutilizable")
public record TemplateResponse(
        UUID id,
        @Schema(example = "Gastos fijos") String name,
        String description,
        String icon,
        List<TemplateItemResponse> items,

        @Schema(description = "Suma de los ítems con importe fijo. Los variables no cuentan.")
        BigDecimal fixedTotal,

        @Schema(description = "Cuántos ítems necesitan que indiques el importe al aplicar")
        int itemsRequiringAmount,

        Instant createdAt,
        Instant updatedAt
) {
}
