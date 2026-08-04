package com.numi.modules.recurring.repository;

import com.numi.modules.recurring.entity.OccurrenceStatus;
import com.numi.modules.recurring.entity.RecurringOccurrence;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecurringOccurrenceRepository extends JpaRepository<RecurringOccurrence, UUID> {

    /**
     * Con la regla, su categoría y su usuario: confirmarla necesita las tres, y
     * sin el fetch join serían tres consultas más.
     */
    @Query("""
            SELECT o FROM RecurringOccurrence o
              JOIN FETCH o.recurringTransaction r
              JOIN FETCH r.category
             WHERE o.id = :id AND r.user.id = :userId
            """)
    Optional<RecurringOccurrence> findByIdAndUserId(@Param("id") UUID id, @Param("userId") UUID userId);

    @Query("""
            SELECT o FROM RecurringOccurrence o
             WHERE o.recurringTransaction.id = :recurringId
               AND o.recurringTransaction.user.id = :userId
               AND (:status IS NULL OR o.status = :status)
             ORDER BY o.scheduledDate DESC
            """)
    List<RecurringOccurrence> findByRecurring(@Param("recurringId") UUID recurringId,
                                              @Param("userId") UUID userId,
                                              @Param("status") OccurrenceStatus status);

    /**
     * Comprobación previa a generar. No basta por sí sola —entre el SELECT y el
     * INSERT cabe otro scheduler— pero evita el trabajo en el caso normal. La
     * garantía real es la restricción única.
     */
    boolean existsByRecurringTransactionIdAndScheduledDate(UUID recurringId, LocalDate scheduledDate);

    /** Las que esperan confirmación. Lo usará el dashboard. */
    @Query("""
            SELECT o FROM RecurringOccurrence o
              JOIN FETCH o.recurringTransaction r
              JOIN FETCH r.category
             WHERE r.user.id = :userId
               AND o.status = com.numi.modules.recurring.entity.OccurrenceStatus.PENDING
             ORDER BY o.scheduledDate
            """)
    List<RecurringOccurrence> findPendingForUser(@Param("userId") UUID userId);
}
