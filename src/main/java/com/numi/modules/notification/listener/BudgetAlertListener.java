package com.numi.modules.notification.listener;

import com.numi.common.event.BudgetSpendingChangedEvent;
import com.numi.modules.notification.service.BudgetAlertNotifier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
@Slf4j
public class BudgetAlertListener {

    private final BudgetAlertNotifier notifier;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSpendingChanged(BudgetSpendingChangedEvent event) {
        try {
            int emitted = notifier.check(event.userId(), event.period());
            if (emitted > 0) {
                log.info("Aviso(s) de presupuesto en tiempo real: {} (usuario {})",
                        emitted, event.userId());
            }
        } catch (Exception e) {
            log.error("Fallo evaluando el aviso de presupuesto tras un gasto (usuario {}): {}",
                    event.userId(), e.getMessage(), e);
        }
    }
}
