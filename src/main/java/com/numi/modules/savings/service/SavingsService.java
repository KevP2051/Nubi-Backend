package com.numi.modules.savings.service;

import com.numi.modules.savings.dto.CreateContributionRequest;
import com.numi.modules.savings.dto.CreateSavingsGoalRequest;
import com.numi.modules.savings.dto.UpdateSavingsGoalRequest;
import com.numi.modules.savings.entity.GoalStatus;
import com.numi.modules.savings.entity.SavingsContribution;
import com.numi.modules.savings.entity.SavingsGoal;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface SavingsService {

    List<SavingsGoal> list(UUID userId, GoalStatus status);

    SavingsGoal get(UUID userId, UUID goalId);

    SavingsGoal create(UUID userId, CreateSavingsGoalRequest request);

    SavingsGoal update(UUID userId, UUID goalId, UpdateSavingsGoalRequest request);

    void delete(UUID userId, UUID goalId);

    /** Acumulado de una meta. Se calcula, no se almacena. */
    BigDecimal balanceOf(UUID userId, UUID goalId);

    /** Acumulados de todas las metas, en una consulta. Evita el N+1 al listar. */
    Map<UUID, BigDecimal> balances(UUID userId);

    List<SavingsContribution> contributions(UUID userId, UUID goalId);

    /**
     * Aporte o retiro. Si {@code createTransaction} es true, genera un gasto real
     * en la categoría de Ahorro (decisión #3).
     */
    SavingsContribution addContribution(UUID userId, UUID goalId, CreateContributionRequest request);

    void deleteContribution(UUID userId, UUID goalId, UUID contributionId);
}
