package com.numi.modules.savings.repository;

import com.numi.modules.savings.entity.SavingsContribution;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SavingsContributionRepository extends JpaRepository<SavingsContribution, UUID> {

    Optional<SavingsContribution> findByIdAndUserId(UUID id, UUID userId);

    @Query("""
            SELECT c FROM SavingsContribution c
             WHERE c.goal.id = :goalId AND c.user.id = :userId
             ORDER BY c.contributionDate DESC, c.createdAt DESC
            """)
    List<SavingsContribution> findByGoal(@Param("goalId") UUID goalId, @Param("userId") UUID userId);
}
