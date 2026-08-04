package com.numi.modules.budget.mapper;

import com.numi.modules.budget.dto.BudgetCategoryLimitResponse;
import com.numi.modules.budget.dto.BudgetResponse;
import com.numi.modules.budget.entity.Budget;
import com.numi.modules.budget.entity.BudgetCategoryLimit;
import com.numi.modules.budget.service.BudgetService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class BudgetMapper {

    private final BudgetService budgetService;

    public BudgetResponse toResponse(Budget budget) {
        return new BudgetResponse(
                budget.getId(),
                budget.yearMonth().getYear(),
                budget.yearMonth().getMonthValue(),
                budget.getTotalLimit(),
                budget.getNotes(),
                budget.getCategoryLimits().stream().map(this::toLimitResponse).toList(),
                budgetService.warningsFor(budget),
                budget.getCreatedAt(),
                budget.getUpdatedAt());
    }

    public BudgetResponse toSummaryResponse(Budget budget) {
        return new BudgetResponse(
                budget.getId(),
                budget.yearMonth().getYear(),
                budget.yearMonth().getMonthValue(),
                budget.getTotalLimit(),
                budget.getNotes(),
                List.of(),
                List.of(),
                budget.getCreatedAt(),
                budget.getUpdatedAt());
    }

    public BudgetCategoryLimitResponse toLimitResponse(BudgetCategoryLimit limit) {
        return new BudgetCategoryLimitResponse(
                limit.getId(),
                limit.getCategory().getId(),
                limit.getCategory().getName(),
                limit.getCategory().getIcon(),
                limit.getCategory().getColor(),
                limit.getLimitAmount(),
                limit.getAlertThresholdPercent());
    }
}
