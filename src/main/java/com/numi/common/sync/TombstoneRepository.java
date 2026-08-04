package com.numi.common.sync;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface TombstoneRepository extends JpaRepository<Tombstone, UUID> {

    @Modifying
    @Query(value = """
            INSERT INTO sync_tombstones (user_id, entity_type, entity_id, deleted_at)
            VALUES (:userId, :entityType, :entityId, :deletedAt)
            ON CONFLICT (user_id, entity_type, entity_id)
            DO UPDATE SET deleted_at = EXCLUDED.deleted_at
            """, nativeQuery = true)
    void record(@Param("userId") UUID userId,
                @Param("entityType") String entityType,
                @Param("entityId") UUID entityId,
                @Param("deletedAt") Instant deletedAt);

    List<Tombstone> findByUserIdAndDeletedAtGreaterThanOrderByDeletedAtAscIdAsc(
            UUID userId, Instant since, Limit limit);

    @Modifying
    @Query("DELETE FROM Tombstone t WHERE t.deletedAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") Instant cutoff);
}
