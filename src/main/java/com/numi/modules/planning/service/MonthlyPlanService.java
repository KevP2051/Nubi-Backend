package com.numi.modules.planning.service;

import com.numi.modules.planning.dto.CreateMonthlyPlanRequest;
import com.numi.modules.planning.dto.PlanExecutionResponse;
import com.numi.modules.planning.dto.PlanItemRequest;
import com.numi.modules.planning.dto.UpdateMonthlyPlanRequest;
import com.numi.modules.planning.entity.MonthlyPlan;
import com.numi.modules.planning.entity.MonthlyPlanItem;

import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

public interface MonthlyPlanService {

    List<MonthlyPlan> list(UUID userId, Integer year);

    /** @throws com.numi.common.exception.ResourceNotFoundException si no existe */
    MonthlyPlan getByPeriod(UUID userId, YearMonth period);

    MonthlyPlan getById(UUID userId, UUID planId);

    MonthlyPlan create(UUID userId, CreateMonthlyPlanRequest request);

    MonthlyPlan update(UUID userId, UUID planId, UpdateMonthlyPlanRequest request);

    void delete(UUID userId, UUID planId);

    MonthlyPlanItem addItem(UUID userId, UUID planId, PlanItemRequest request);

    MonthlyPlanItem updateItem(UUID userId, UUID planId, UUID itemId, PlanItemRequest request);

    void removeItem(UUID userId, UUID planId, UUID itemId);

    PlanExecutionResponse execution(UUID userId, YearMonth period);

    List<String> warningsFor(MonthlyPlan plan);
}
