package com.numi.modules.savings.repository;

import com.numi.modules.savings.entity.GoalStatus;
import com.numi.modules.savings.entity.SavingsGoal;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface SavingsGoalRepository extends JpaRepository<SavingsGoal, UUID> {

    Optional<SavingsGoal> findByIdAndUserId(UUID id, UUID userId);

    @Query("""
            SELECT g FROM SavingsGoal g
             WHERE g.user.id = :userId
               AND (:status IS NULL OR g.status = :status)
             ORDER BY g.status, g.targetDate ASC NULLS LAST, g.createdAt DESC
            """)
    List<SavingsGoal> search(@Param("userId") UUID userId, @Param("status") GoalStatus status);

    @Query("""
            SELECT COUNT(g) > 0 FROM SavingsGoal g
             WHERE g.user.id = :userId
               AND lower(g.name) = lower(:name)
               AND g.status <> com.numi.modules.savings.entity.GoalStatus.CANCELLED
               AND (:excludeId IS NULL OR g.id <> :excludeId)
            """)
    boolean existsActiveWithName(@Param("userId") UUID userId,
                                 @Param("name") String name,
                                 @Param("excludeId") UUID excludeId);

    /**
     * Lo acumulado de UNA meta, sumado por Postgres.
     * <p>
     * Los retiros restan vía CASE: así el saldo sale de la propia consulta y no
     * hay que traerse las contribuciones para recorrerlas.
     */
    @Query("""
            SELECT COALESCE(SUM(
                       CASE WHEN c.type = com.numi.modules.savings.entity.ContributionType.DEPOSIT
                            THEN c.amount ELSE -c.amount END), 0)
              FROM SavingsContribution c
             WHERE c.goal.id = :goalId
            """)
    BigDecimal balanceOf(@Param("goalId") UUID goalId);

    /**
     * Lo acumulado de TODAS las metas del usuario, en una consulta.
     * <p>
     * Existe para que listar 8 metas no dispare 8 consultas de saldo (N+1). Lo
     * usará también el dashboard.
     */
    @Query("""
            SELECT c.goal.id, COALESCE(SUM(
                       CASE WHEN c.type = com.numi.modules.savings.entity.ContributionType.DEPOSIT
                            THEN c.amount ELSE -c.amount END), 0)
              FROM SavingsContribution c
             WHERE c.user.id = :userId
             GROUP BY c.goal.id
            """)
    List<Object[]> balancesByGoalRaw(@Param("userId") UUID userId);

    /** Envoltorio tipado de {@link #balancesByGoalRaw}. */
    default Map<UUID, BigDecimal> balancesByGoal(UUID userId) {
        return balancesByGoalRaw(userId).stream()
                .collect(java.util.stream.Collectors.toMap(
                        row -> (UUID) row[0],
                        row -> (BigDecimal) row[1]));
    }
}
