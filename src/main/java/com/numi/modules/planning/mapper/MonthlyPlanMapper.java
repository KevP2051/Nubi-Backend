package com.numi.modules.planning.mapper;

import com.numi.modules.planning.dto.MonthlyPlanItemResponse;
import com.numi.modules.planning.dto.MonthlyPlanResponse;
import com.numi.modules.planning.entity.MonthlyPlan;
import com.numi.modules.planning.entity.MonthlyPlanItem;
import com.numi.modules.planning.service.MonthlyPlanService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class MonthlyPlanMapper {

    private final MonthlyPlanService planService;

    public MonthlyPlanResponse toResponse(MonthlyPlan plan) {
        return new MonthlyPlanResponse(
                plan.getId(),
                plan.yearMonth().getYear(),
                plan.yearMonth().getMonthValue(),
                plan.getExpectedIncome(),
                plan.getExpectedExpense(),
                plan.getExpectedSavings(),
                plan.projectedBalance(),
                plan.getNotes(),
                plan.getItems().stream().map(this::toItemResponse).toList(),
                planService.warningsFor(plan),
                plan.getCreatedAt(),
                plan.getUpdatedAt());
    }

    public MonthlyPlanResponse toSummaryResponse(MonthlyPlan plan) {
        return new MonthlyPlanResponse(
                plan.getId(),
                plan.yearMonth().getYear(),
                plan.yearMonth().getMonthValue(),
                plan.getExpectedIncome(),
                plan.getExpectedExpense(),
                plan.getExpectedSavings(),
                plan.projectedBalance(),
                plan.getNotes(),
                List.of(),
                List.of(),
                plan.getCreatedAt(),
                plan.getUpdatedAt());
    }

    public MonthlyPlanItemResponse toItemResponse(MonthlyPlanItem item) {
        return new MonthlyPlanItemResponse(
                item.getId(),
                item.getCategory().getId(),
                item.getCategory().getName(),
                item.getCategory().getIcon(),
                item.getCategory().getColor(),
                item.getType(),
                item.getExpectedAmount(),
                item.getDescription());
    }
}
