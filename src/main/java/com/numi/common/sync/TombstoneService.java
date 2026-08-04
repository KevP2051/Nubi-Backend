package com.numi.common.sync;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TombstoneService {

    public static final int RETENTION_DAYS = 90;

    private final TombstoneRepository repository;

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(UUID userId, SyncEntityType entityType, UUID entityId) {
        repository.record(userId, entityType.name(), entityId, Instant.now());
    }

    public Instant retentionCutoff() {
        return Instant.now().minus(RETENTION_DAYS, ChronoUnit.DAYS);
    }
}
