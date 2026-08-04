package com.numi.modules.auth.scheduler;

import com.numi.modules.auth.repository.PasswordResetTokenRepository;
import com.numi.modules.auth.repository.RefreshTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(prefix = "numi.scheduler", name = "enabled", havingValue = "true", matchIfMissing = true)
public class TokenCleanupJob {

    private static final int RETENTION_DAYS = 7;

    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordResetTokenRepository resetTokenRepository;

    @Scheduled(cron = "${numi.scheduler.token-cleanup-cron:0 0 3 * * *}", zone = "UTC")
    @SchedulerLock(name = "tokenCleanup", lockAtMostFor = "15m", lockAtLeastFor = "1m")
    @Transactional
    public void purgeExpiredTokens() {
        Instant cutoff = Instant.now().minus(RETENTION_DAYS, ChronoUnit.DAYS);

        int refresh = refreshTokenRepository.deleteExpiredBefore(cutoff);
        int reset = resetTokenRepository.deleteExpiredBefore(cutoff);

        if (refresh + reset > 0) {
            log.info("Purga de tokens: {} refresh y {} de recuperación eliminados (caducados antes de {})",
                    refresh, reset, cutoff);
        }
    }
}
