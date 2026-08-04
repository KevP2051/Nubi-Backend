package com.numi.common.event;

import java.time.YearMonth;
import java.util.UUID;

public record BudgetSpendingChangedEvent(UUID userId, YearMonth period) {
}
