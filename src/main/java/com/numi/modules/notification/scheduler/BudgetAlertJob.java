package com.numi.modules.notification.scheduler;

import com.numi.common.util.PeriodUtils;
import com.numi.modules.budget.entity.Budget;
import com.numi.modules.budget.repository.BudgetRepository;
import com.numi.modules.notification.service.BudgetAlertNotifier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(prefix = "numi.scheduler", name = "enabled", havingValue = "true", matchIfMissing = true)
public class BudgetAlertJob {

    private final BudgetRepository budgetRepository;
    private final BudgetAlertNotifier notifier;

    /**
     * A las 08:00: a esa hora el aviso es accionable. Mandarlo de madrugada, con
     * el resto de jobs, significaría que el usuario lo ve entre veinte
     * notificaciones a las 7 de la mañana.
     */
    @Scheduled(cron = "${numi.scheduler.budget-alert-cron:0 0 8 * * *}", zone = "UTC")
    @SchedulerLock(name = "budgetAlert", lockAtMostFor = "20m", lockAtLeastFor = "5m")
    public void checkBudgets() {
        YearMonth period = YearMonth.now(ZoneOffset.UTC);
        List<Budget> budgets = budgetRepository.findAllWithLimitsByPeriod(PeriodUtils.toPeriodStart(period));

        if (budgets.isEmpty()) {
            log.debug("No hay presupuestos con límites para {}", period);
            return;
        }

        int alerts = 0;
        for (Budget budget : budgets) {
            try {
                alerts += notifier.check(budget.getUser().getId(), period);
            } catch (Exception e) {
                log.error("Fallo revisando el presupuesto {} (usuario {}): {}",
                        budget.getId(), budget.getUser().getId(), e.getMessage(), e);
            }
        }

        log.info("Revisión de presupuestos de {}: {} presupuesto(s), {} aviso(s) emitido(s)",
                period, budgets.size(), alerts);
    }
}
