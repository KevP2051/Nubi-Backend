package com.numi.common.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.data.domain.Page;

import java.util.List;
import java.util.function.Function;

@Schema(description = "Página de resultados")
public record PageResponse<T>(

        List<T> content,

        @Schema(example = "0", description = "Índice de página, base 0")
        int page,

        @Schema(example = "20")
        int size,

        @Schema(example = "137")
        long totalElements,

        @Schema(example = "7")
        int totalPages,

        boolean first,
        boolean last
) {

    public static <E, D> PageResponse<D> from(Page<E> page, Function<E, D> mapper) {
        return new PageResponse<>(
                page.getContent().stream().map(mapper).toList(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.isFirst(),
                page.isLast());
    }
}
