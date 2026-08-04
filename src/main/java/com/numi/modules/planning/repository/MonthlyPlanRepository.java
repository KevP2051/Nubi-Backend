package com.numi.modules.planning.repository;

import com.numi.modules.planning.entity.MonthlyPlan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MonthlyPlanRepository extends JpaRepository<MonthlyPlan, UUID> {

    Optional<MonthlyPlan> findByIdAndUserId(UUID id, UUID userId);

    /**
     * Con los ítems y sus categorías cargados: el detalle del plan los muestra
     * siempre, y sin el fetch join serían N+1 consultas.
     */
    @Query("""
            SELECT p FROM MonthlyPlan p
              LEFT JOIN FETCH p.items i
              LEFT JOIN FETCH i.category
             WHERE p.id = :id AND p.user.id = :userId
            """)
    Optional<MonthlyPlan> findByIdAndUserIdWithItems(@Param("id") UUID id, @Param("userId") UUID userId);

    @Query("""
            SELECT p FROM MonthlyPlan p
              LEFT JOIN FETCH p.items i
              LEFT JOIN FETCH i.category
             WHERE p.user.id = :userId AND p.period = :period
            """)
    Optional<MonthlyPlan> findByUserIdAndPeriodWithItems(@Param("userId") UUID userId,
                                                         @Param("period") LocalDate period);

    boolean existsByUserIdAndPeriod(UUID userId, LocalDate period);

    /**
     * Listado de un año, o de todos si {@code from}/{@code to} son null.
     * <p>
     * Sin fetch join: un listado no necesita los ítems y traerlos multiplicaría
     * las filas. El detalle usa las consultas de arriba.
     */
    @Query("""
            SELECT p FROM MonthlyPlan p
             WHERE p.user.id = :userId
               AND (CAST(:from AS date) IS NULL OR p.period >= :from)
               AND (CAST(:to AS date) IS NULL OR p.period <= :to)
             ORDER BY p.period DESC
            """)
    List<MonthlyPlan> findByUserIdAndPeriodRange(@Param("userId") UUID userId,
                                                 @Param("from") LocalDate from,
                                                 @Param("to") LocalDate to);
}
