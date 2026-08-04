package com.numi.modules.notification.scheduler;

import com.numi.common.util.MoneyFormat;
import com.numi.modules.notification.entity.NotificationType;
import com.numi.modules.notification.service.NotificationService;
import com.numi.modules.recurring.entity.RecurringTransaction;
import com.numi.modules.recurring.repository.RecurringTransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(prefix = "numi.scheduler", name = "enabled", havingValue = "true", matchIfMissing = true)
public class UpcomingExpensesJob {

    private static final int NOTICE_DAYS = 3;

    private final RecurringTransactionRepository recurringRepository;
    private final NotificationService notificationService;

    @Scheduled(cron = "${numi.scheduler.upcoming-cron:0 30 8 * * *}", zone = "UTC")
    @SchedulerLock(name = "upcomingExpenses", lockAtMostFor = "20m", lockAtLeastFor = "5m")
    public void notifyUpcoming() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate until = today.plusDays(NOTICE_DAYS);

        List<RecurringTransaction> upcoming = recurringRepository.findAllUpcoming(until);

        if (upcoming.isEmpty()) {
            log.debug("No hay recurrentes venciendo antes de {}", until);
            return;
        }

        int emitted = 0;
        for (RecurringTransaction rule : upcoming) {
            try {
                String dedupeKey = "upcoming:%s:%s".formatted(rule.getId(), rule.getNextOccurrenceDate());

                long days = java.time.temporal.ChronoUnit.DAYS.between(today, rule.getNextOccurrenceDate());

                boolean created = notificationService.notify(
                        rule.getUser().getId(),
                        NotificationType.UPCOMING_RECURRING,
                        dedupeKey,
                        "Gasto recurrente próximo",
                        buildMessage(rule, days),
                        Map.of(
                                "recurringId", rule.getId().toString(),
                                "date", rule.getNextOccurrenceDate().toString()));

                if (created) {
                    emitted++;
                }
            } catch (Exception e) {
                log.error("Fallo avisando de la recurrencia {}: {}", rule.getId(), e.getMessage(), e);
            }
        }

        log.info("Avisos de vencimientos próximos: {} emitido(s) de {} regla(s)", emitted, upcoming.size());
    }

    private String buildMessage(RecurringTransaction rule, long days) {
        String when = switch ((int) days) {
            case 0 -> "hoy";
            case 1 -> "mañana";
            default -> "en %d días".formatted(days);
        };

        String action = rule.isAutoPost()
                ? "Se registrará solo."
                : "Tendrás que confirmarlo.";

        return "%s (%s) vence %s. %s".formatted(
                rule.getDescription(), MoneyFormat.cop(rule.getAmount()), when, action);
    }
}
