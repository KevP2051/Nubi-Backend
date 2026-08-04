package com.numi.modules.budget.service;

import com.numi.modules.budget.dto.BudgetTrackingResponse;
import com.numi.modules.budget.dto.CategoryLimitRequest;
import com.numi.modules.budget.dto.CreateBudgetRequest;
import com.numi.modules.budget.dto.UpdateBudgetRequest;
import com.numi.modules.budget.entity.Budget;
import com.numi.modules.budget.entity.BudgetCategoryLimit;

import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BudgetService {

    List<Budget> list(UUID userId, Integer year);

    Budget getByPeriod(UUID userId, YearMonth period);

    Budget getById(UUID userId, UUID budgetId);

    Budget create(UUID userId, CreateBudgetRequest request);

    Budget update(UUID userId, UUID budgetId, UpdateBudgetRequest request);

    void delete(UUID userId, UUID budgetId);

    BudgetCategoryLimit addLimit(UUID userId, UUID budgetId, CategoryLimitRequest request);

    BudgetCategoryLimit updateLimit(UUID userId, UUID budgetId, UUID limitId, CategoryLimitRequest request);

    void removeLimit(UUID userId, UUID budgetId, UUID limitId);

    /**
     * Seguimiento en vivo: el gasto se suma en Postgres en cada llamada.
     *
     * @throws com.numi.common.exception.ResourceNotFoundException si el mes no
     *         tiene presupuesto
     */
    BudgetTrackingResponse tracking(UUID userId, YearMonth period);

    
    Optional<BudgetTrackingResponse> findTracking(UUID userId, YearMonth period);

    Budget copyFrom(UUID userId, UUID budgetId, YearMonth sourcePeriod);

    /**
     * Materializa un plan en presupuesto: el pronóstico se convierte en límites.
     * <p>
     * Es el puente entre las dos entidades separadas de la decisión #4. Vive en
     * budget y no en planning porque el grafo del diseño dice
     * {@code budget → planning}, nunca al revés.
     * <p>
     * <b>Idempotente.</b> Crea el presupuesto si no existe y lo pone al día si ya
     * está: el plan es la fuente única de los montos, así que cada llamada los
     * reescribe, añade los límites de categorías nuevas y quita los de las que
     * salieron del plan. El {@code alertThresholdPercent} <b>no</b> se toca: el
     * monto lo decide el plan, pero cuándo avisar es una preferencia del usuario.
     *
     * @param period el mes del plan a materializar
     */
    Budget syncFromPlan(UUID userId, YearMonth period);

    /** Avisos no bloqueantes del presupuesto. */
    List<String> warningsFor(Budget budget);
}
