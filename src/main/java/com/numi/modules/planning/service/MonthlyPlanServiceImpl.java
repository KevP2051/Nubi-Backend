package com.numi.modules.planning.service;

import com.numi.common.enums.TransactionType;
import com.numi.common.exception.ConflictException;
import com.numi.common.exception.ResourceNotFoundException;
import com.numi.common.sync.SyncEntityType;
import com.numi.common.sync.TombstoneService;
import com.numi.common.util.MoneyFormat;
import com.numi.common.util.PeriodUtils;
import com.numi.modules.category.entity.Category;
import com.numi.modules.category.service.CategoryService;
import com.numi.modules.planning.dto.CreateMonthlyPlanRequest;
import com.numi.modules.planning.dto.PlanExecutionResponse;
import com.numi.modules.planning.dto.PlanItemRequest;
import com.numi.modules.planning.dto.UpdateMonthlyPlanRequest;
import com.numi.modules.planning.entity.MonthlyPlan;
import com.numi.modules.planning.entity.MonthlyPlanItem;
import com.numi.modules.planning.repository.MonthlyPlanRepository;
import com.numi.modules.transaction.repository.CategorySpending;
import com.numi.modules.transaction.service.TransactionService;
import com.numi.modules.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class MonthlyPlanServiceImpl implements MonthlyPlanService {

    private final MonthlyPlanRepository planRepository;
    private final CategoryService categoryService;
    private final TransactionService transactionService;
    private final UserService userService;
    private final TombstoneService tombstoneService;

    @Override
    public List<MonthlyPlan> list(UUID userId, Integer year) {
        LocalDate from = year != null ? LocalDate.of(year, 1, 1) : null;
        LocalDate to = year != null ? LocalDate.of(year, 12, 1) : null;
        return planRepository.findByUserIdAndPeriodRange(userId, from, to);
    }

    @Override
    public MonthlyPlan getByPeriod(UUID userId, YearMonth period) {
        return planRepository.findByUserIdAndPeriodWithItems(userId, PeriodUtils.toPeriodStart(period))
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No hay planificación para %s".formatted(period)));
    }

    @Override
    public MonthlyPlan getById(UUID userId, UUID planId) {
        return planRepository.findByIdAndUserIdWithItems(planId, userId)
                .orElseThrow(() -> ResourceNotFoundException.of("Planificación", planId));
    }

    @Override
    @Transactional
    public MonthlyPlan create(UUID userId, CreateMonthlyPlanRequest request) {
        YearMonth period = PeriodUtils.parse(request.year(), request.month());
        LocalDate periodStart = PeriodUtils.toPeriodStart(period);

        if (planRepository.existsByUserIdAndPeriod(userId, periodStart)) {
            throw new ConflictException(
                    "Ya existe una planificación para %s. Edítala en vez de crear otra.".formatted(period));
        }

        MonthlyPlan plan = MonthlyPlan.builder()
                .user(userService.getById(userId))
                .period(periodStart)
                .expectedIncome(zeroIfNull(request.expectedIncome()))
                .expectedExpense(zeroIfNull(request.expectedExpense()))
                .expectedSavings(zeroIfNull(request.expectedSavings()))
                .notes(trimToNull(request.notes()))
                .build();

        if (request.items() != null) {
            for (PlanItemRequest item : request.items()) {
                plan.addItem(buildItem(userId, plan, item));
            }
        }

        plan.raiseTotalsToItems();

        if (request.expectedSavings() == null) {
            plan.setExpectedSavings(plan.projectedBalance().max(BigDecimal.ZERO));
        }

        return planRepository.save(plan);
    }

    @Override
    @Transactional
    public MonthlyPlan update(UUID userId, UUID planId, UpdateMonthlyPlanRequest request) {
        MonthlyPlan plan = getById(userId, planId);

        plan.setExpectedIncome(request.expectedIncome());
        plan.setExpectedExpense(request.expectedExpense());
        plan.setExpectedSavings(request.expectedSavings());
        plan.setNotes(trimToNull(request.notes()));
        plan.raiseTotalsToItems();

        return plan;
    }

    @Override
    @Transactional
    public void delete(UUID userId, UUID planId) {
        planRepository.delete(getById(userId, planId));

        tombstoneService.record(userId, SyncEntityType.MONTHLY_PLAN, planId);
    }

    @Override
    @Transactional
    public MonthlyPlanItem addItem(UUID userId, UUID planId, PlanItemRequest request) {
        MonthlyPlan plan = getById(userId, planId);

        MonthlyPlanItem item = buildItem(userId, plan, request);
        plan.addItem(item);
        plan.raiseTotalsToItems();

        planRepository.flush(); // fuerza el id del ítem antes de mapearlo a DTO
        return item;
    }

    private MonthlyPlanItem buildItem(UUID userId, MonthlyPlan plan, PlanItemRequest request) {
        Category category = categoryService.get(userId, request.categoryId());

        boolean alreadyPlanned = plan.getItems().stream()
                .anyMatch(i -> i.getCategory().getId().equals(category.getId()));
        if (alreadyPlanned) {
            throw new ConflictException(
                    "La categoría '%s' ya está en este plan. Edita esa línea.".formatted(category.getName()));
        }

        return MonthlyPlanItem.builder()
                .category(category)
                .type(category.getType())
                .expectedAmount(request.expectedAmount())
                .description(trimToNull(request.description()))
                .build();
    }

    @Override
    @Transactional
    public MonthlyPlanItem updateItem(UUID userId, UUID planId, UUID itemId, PlanItemRequest request) {
        MonthlyPlan plan = getById(userId, planId);

        MonthlyPlanItem item = findItem(plan, itemId);
        Category category = categoryService.get(userId, request.categoryId());

        boolean movingToTakenCategory = !item.getCategory().getId().equals(category.getId())
                && plan.getItems().stream()
                        .anyMatch(i -> !i.getId().equals(itemId) && i.getCategory().getId().equals(category.getId()));
        if (movingToTakenCategory) {
            throw new ConflictException(
                    "La categoría '%s' ya está en este plan.".formatted(category.getName()));
        }

        item.setCategory(category);
        item.setType(category.getType());
        item.setExpectedAmount(request.expectedAmount());
        item.setDescription(trimToNull(request.description()));
        plan.raiseTotalsToItems();
        return item;
    }

    @Override
    @Transactional
    public void removeItem(UUID userId, UUID planId, UUID itemId) {
        MonthlyPlan plan = getById(userId, planId);
        plan.removeItem(findItem(plan, itemId));
    }

    @Override
    public PlanExecutionResponse execution(UUID userId, YearMonth period) {
        MonthlyPlan plan = getByPeriod(userId, period);

        LocalDate from = PeriodUtils.toPeriodStart(period);
        LocalDate to = PeriodUtils.toPeriodEnd(period);

        BigDecimal actualIncome = transactionService.totalByType(userId, TransactionType.INCOME, from, to);
        BigDecimal actualExpense = transactionService.totalByType(userId, TransactionType.EXPENSE, from, to);

        BigDecimal actualSavings = actualIncome.subtract(actualExpense);

        return new PlanExecutionResponse(
                period.getYear(),
                period.getMonthValue(),
                PlanExecutionResponse.Comparison.of(plan.getExpectedIncome(), actualIncome),
                PlanExecutionResponse.Comparison.of(plan.getExpectedExpense(), actualExpense),
                PlanExecutionResponse.Comparison.of(plan.getExpectedSavings(), actualSavings),
                categoryComparisons(userId, plan, from, to));
    }

    private List<PlanExecutionResponse.CategoryComparison> categoryComparisons(
            UUID userId, MonthlyPlan plan, LocalDate from, LocalDate to) {

        if (plan.getItems().isEmpty()) {
            return List.of();
        }

        Map<UUID, CategorySpending> expenses = transactionService.spendingByCategory(userId, TransactionType.EXPENSE,
                from, to);
        Map<UUID, CategorySpending> incomes = transactionService.spendingByCategory(userId, TransactionType.INCOME,
                from, to);

        List<PlanExecutionResponse.CategoryComparison> comparisons = new ArrayList<>();

        for (MonthlyPlanItem item : plan.getItems()) {
            Map<UUID, CategorySpending> source = item.getType() == TransactionType.INCOME ? incomes : expenses;

            CategorySpending spending = source.get(item.getCategory().getId());
            BigDecimal actual = spending != null ? spending.total() : BigDecimal.ZERO;

            comparisons.add(new PlanExecutionResponse.CategoryComparison(
                    item.getCategory().getId(),
                    item.getCategory().getName(),
                    item.getCategory().getIcon(),
                    item.getCategory().getColor(),
                    item.getExpectedAmount(),
                    actual,
                    actual.subtract(item.getExpectedAmount()),
                    PlanExecutionResponse.percentOf(actual, item.getExpectedAmount())));
        }
        return comparisons;
    }

    @Override
    public List<String> warningsFor(MonthlyPlan plan) {
        BigDecimal projected = plan.projectedBalance();
        if (projected.compareTo(plan.getExpectedSavings()) >= 0) {
            return List.of();
        }
        return List.of(("Quieres ahorrar %s este mes, pero con lo que planeaste ingresar y gastar "
                + "solo te sobrarían %s. Sube los ingresos, recorta gastos o baja la meta de ahorro.")
                .formatted(MoneyFormat.cop(plan.getExpectedSavings()), MoneyFormat.cop(projected)));
    }

    private MonthlyPlanItem findItem(MonthlyPlan plan, UUID itemId) {
        return plan.getItems().stream()
                .filter(i -> i.getId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> ResourceNotFoundException.of("Línea del plan", itemId));
    }

    private BigDecimal zeroIfNull(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
