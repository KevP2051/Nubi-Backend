package com.numi.modules.dashboard.repository.query;

import java.math.BigDecimal;
import java.util.UUID;

public record CategoryTotal(
        UUID categoryId,
        String categoryName,
        String categoryIcon,
        String categoryColor,
        BigDecimal total,
        long count
) {
}
