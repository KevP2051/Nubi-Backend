package com.numi.common.sync;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(prefix = "numi.scheduler", name = "enabled", havingValue = "true", matchIfMissing = true)
public class TombstonePurgeJob {

    private final TombstoneRepository repository;
    private final TombstoneService tombstoneService;

    @Scheduled(cron = "${numi.scheduler.tombstone-purge-cron:0 30 3 * * *}", zone = "UTC")
    @SchedulerLock(name = "tombstonePurge", lockAtMostFor = "15m", lockAtLeastFor = "1m")
    @Transactional
    public void purgeOldTombstones() {
        Instant cutoff = tombstoneService.retentionCutoff();
        int removed = repository.deleteOlderThan(cutoff);

        if (removed > 0) {
            log.info("Purga de lápidas: {} eliminadas (borrados anteriores a {})", removed, cutoff);
        }
    }
}
