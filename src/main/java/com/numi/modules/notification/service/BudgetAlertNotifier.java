package com.numi.modules.notification.service;

import com.numi.common.util.MoneyFormat;
import com.numi.modules.budget.dto.BudgetStatus;
import com.numi.modules.budget.dto.BudgetTrackingResponse;
import com.numi.modules.budget.service.BudgetService;
import com.numi.modules.notification.entity.NotificationType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.YearMonth;
import java.util.Map;
import java.util.UUID;

@Component
@RequiredArgsConstructor
@Slf4j
public class BudgetAlertNotifier {

    private final BudgetService budgetService;
    private final NotificationService notificationService;

    /**
     * Emite los avisos pendientes del presupuesto del usuario en {@code period}.
     * Seguro de llamar a menudo (deduplicado). Sin presupuesto → no hace nada.
     *
     * @return cuántos avisos nuevos se crearon.
     */
    public int check(UUID userId, YearMonth period) {
        return budgetService.findTracking(userId, period)
                .map(tracking -> emit(userId, period, tracking))
                .orElse(0);
    }

    private int emit(UUID userId, YearMonth period, BudgetTrackingResponse tracking) {
        int emitted = 0;
        for (BudgetTrackingResponse.CategoryTracking category : tracking.categories()) {
            if (category.status() == BudgetStatus.OK) {
                continue;
            }
            boolean exceeded = category.status() == BudgetStatus.EXCEEDED;

            String dedupeKey = "budget:%s:%s:%s".formatted(
                    exceeded ? "exceeded" : "threshold", category.categoryId(), period);

            boolean created = notificationService.notify(
                    userId,
                    exceeded ? NotificationType.BUDGET_EXCEEDED : NotificationType.BUDGET_THRESHOLD,
                    dedupeKey,
                    exceeded ? "Te pasaste del presupuesto" : "Presupuesto cerca del límite",
                    buildMessage(category, exceeded),
                    Map.of(
                            "categoryId", category.categoryId().toString(),
                            "period", period.toString()));

            if (created) {
                emitted++;
            }
        }
        return emitted;
    }

    private String buildMessage(BudgetTrackingResponse.CategoryTracking category, boolean exceeded) {
        if (exceeded) {
            return "Llevas %s de %s en %s: te pasaste por %s.".formatted(
                    MoneyFormat.cop(category.spent()),
                    MoneyFormat.cop(category.limitAmount()),
                    category.categoryName(),
                    MoneyFormat.cop(category.remaining().abs()));
        }
        return "Llevas el %s de tu límite en %s. Te quedan %s.".formatted(
                MoneyFormat.percent(category.usedPercent()),
                category.categoryName(),
                MoneyFormat.cop(category.remaining()));
    }
}
