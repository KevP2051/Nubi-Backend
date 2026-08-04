package com.numi.modules.budget.repository;

import com.numi.modules.budget.entity.Budget;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BudgetRepository extends JpaRepository<Budget, UUID> {

        Optional<Budget> findByIdAndUserId(UUID id, UUID userId);

        @Query("""
                        SELECT b FROM Budget b
                          LEFT JOIN FETCH b.categoryLimits l
                          LEFT JOIN FETCH l.category
                         WHERE b.id = :id AND b.user.id = :userId
                        """)
        Optional<Budget> findByIdAndUserIdWithLimits(@Param("id") UUID id, @Param("userId") UUID userId);

        @Query("""
                        SELECT b FROM Budget b
                          LEFT JOIN FETCH b.categoryLimits l
                          LEFT JOIN FETCH l.category
                         WHERE b.user.id = :userId AND b.period = :period
                        """)
        Optional<Budget> findByUserIdAndPeriodWithLimits(@Param("userId") UUID userId,
                        @Param("period") LocalDate period);

        boolean existsByUserIdAndPeriod(UUID userId, LocalDate period);

        @Query("""
                        SELECT b FROM Budget b
                         WHERE b.user.id = :userId
                           AND (CAST(:from AS date) IS NULL OR b.period >= :from)
                           AND (CAST(:to AS date) IS NULL OR b.period <= :to)
                         ORDER BY b.period DESC
                        """)
        List<Budget> findByUserIdAndPeriodRange(@Param("userId") UUID userId,
                        @Param("from") LocalDate from,
                        @Param("to") LocalDate to);

        @Query("""
                        SELECT DISTINCT b FROM Budget b
                          JOIN FETCH b.user
                          JOIN b.categoryLimits
                         WHERE b.period = :period
                        """)
        List<Budget> findAllWithLimitsByPeriod(@Param("period") LocalDate period);
}
