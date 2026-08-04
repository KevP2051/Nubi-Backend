package com.numi.modules.recurring.scheduler;

import com.numi.modules.recurring.entity.RecurringTransaction;
import com.numi.modules.recurring.repository.RecurringTransactionRepository;
import com.numi.modules.recurring.service.RecurringService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(prefix = "numi.scheduler", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RecurringGenerationJob {

    private final RecurringTransactionRepository recurringRepository;
    private final RecurringService recurringService;

    /**
     * A las 00:15 UTC. No a las 00:00 en punto: a esa hora arrancan los jobs de
     * medio mundo y la BD tiene picos innecesarios.
     * <p>
     * <b>lockAtLeastFor</b> además de lockAtMostFor: si el job termina en dos
     * segundos, el lock se mantiene 5 minutos igualmente. Sin eso, una instancia
     * con el reloj adelantado podría volver a dispararlo justo después de que
     * otra terminara.
     */
    @Scheduled(cron = "${numi.scheduler.recurring-cron:0 15 0 * * *}", zone = "UTC")
    @SchedulerLock(name = "recurringGeneration", lockAtMostFor = "30m", lockAtLeastFor = "5m")
    public void generateDueTransactions() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        List<RecurringTransaction> due = recurringRepository.findDue(today);
        if (due.isEmpty()) {
            log.debug("No hay recurrencias vencidas para {}", today);
            return;
        }

        log.info("Generación de recurrencias para {}: {} regla(s) vencida(s)", today, due.size());

        int totalGenerated = 0;
        int failed = 0;

        for (RecurringTransaction rule : due) {
            try {
                totalGenerated += recurringService.generateDue(rule.getId(), today);

            } catch (Exception e) {
                failed++;
                log.error("Fallo generando la recurrencia {} (usuario {}): {}",
                        rule.getId(), rule.getUser().getId(), e.getMessage(), e);
            }
        }

        if (failed > 0) {
            log.warn("Generación terminada: {} movimiento(s) creado(s), {} regla(s) fallida(s)",
                    totalGenerated, failed);
        } else {
            log.info("Generación terminada: {} movimiento(s) creado(s)", totalGenerated);
        }
    }
}
