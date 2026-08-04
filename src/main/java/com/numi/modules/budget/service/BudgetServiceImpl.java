package com.numi.modules.budget.service;

import com.numi.common.enums.TransactionType;
import com.numi.common.exception.BusinessRuleException;
import com.numi.common.exception.ConflictException;
import com.numi.common.exception.ResourceNotFoundException;
import com.numi.common.sync.SyncEntityType;
import com.numi.common.sync.TombstoneService;
import com.numi.common.util.MoneyFormat;
import com.numi.common.util.PeriodUtils;
import com.numi.modules.budget.dto.BudgetStatus;
import com.numi.modules.budget.dto.BudgetTrackingResponse;
import com.numi.modules.budget.dto.CategoryLimitRequest;
import com.numi.modules.budget.dto.CreateBudgetRequest;
import com.numi.modules.budget.dto.UpdateBudgetRequest;
import com.numi.modules.budget.entity.Budget;
import com.numi.modules.budget.entity.BudgetCategoryLimit;
import com.numi.modules.budget.repository.BudgetRepository;
import com.numi.modules.category.entity.Category;
import com.numi.modules.category.service.CategoryService;
import com.numi.modules.planning.entity.MonthlyPlan;
import com.numi.modules.planning.entity.MonthlyPlanItem;
import com.numi.modules.planning.service.MonthlyPlanService;
import com.numi.modules.recurring.entity.RecurringTransaction;
import com.numi.modules.recurring.repository.RecurringTransactionRepository;
import com.numi.modules.transaction.repository.CategorySpending;
import com.numi.modules.transaction.service.TransactionService;
import com.numi.modules.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class BudgetServiceImpl implements BudgetService {

    private final BudgetRepository budgetRepository;
    private final CategoryService categoryService;
    private final TransactionService transactionService;
    private final UserService userService;
    private final MonthlyPlanService planService;
    private final RecurringTransactionRepository recurringRepository;
    private final TombstoneService tombstoneService;

    @Override
    public List<Budget> list(UUID userId, Integer year) {
        LocalDate from = year != null ? LocalDate.of(year, 1, 1) : null;
        LocalDate to = year != null ? LocalDate.of(year, 12, 1) : null;
        return budgetRepository.findByUserIdAndPeriodRange(userId, from, to);
    }

    @Override
    public Budget getByPeriod(UUID userId, YearMonth period) {
        return budgetRepository.findByUserIdAndPeriodWithLimits(userId, PeriodUtils.toPeriodStart(period))
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No hay presupuesto para %s".formatted(period)));
    }

    @Override
    public Budget getById(UUID userId, UUID budgetId) {
        return budgetRepository.findByIdAndUserIdWithLimits(budgetId, userId)
                .orElseThrow(() -> ResourceNotFoundException.of("Presupuesto", budgetId));
    }

    @Override
    @Transactional
    public Budget create(UUID userId, CreateBudgetRequest request) {
        YearMonth period = PeriodUtils.parse(request.year(), request.month());
        LocalDate periodStart = PeriodUtils.toPeriodStart(period);

        if (budgetRepository.existsByUserIdAndPeriod(userId, periodStart)) {
            throw new ConflictException(
                    "Ya existe un presupuesto para %s. Edítalo en vez de crear otro.".formatted(period));
        }

        Budget budget = Budget.builder()
                .user(userService.getById(userId))
                .period(periodStart)
                .totalLimit(request.totalLimit())
                .notes(trimToNull(request.notes()))
                .build();

        return budgetRepository.save(budget);
    }

    @Override
    @Transactional
    public Budget update(UUID userId, UUID budgetId, UpdateBudgetRequest request) {
        Budget budget = getById(userId, budgetId);
        budget.setTotalLimit(request.totalLimit());
        budget.setNotes(trimToNull(request.notes()));
        return budget;
    }

    @Override
    @Transactional
    public void delete(UUID userId, UUID budgetId) {
        budgetRepository.delete(getById(userId, budgetId));

        tombstoneService.record(userId, SyncEntityType.BUDGET, budgetId);
    }

    @Override
    @Transactional
    public BudgetCategoryLimit addLimit(UUID userId, UUID budgetId, CategoryLimitRequest request) {
        Budget budget = getById(userId, budgetId);
        Category category = requireExpenseCategory(userId, request.categoryId());

        boolean alreadyLimited = budget.getCategoryLimits().stream()
                .anyMatch(l -> l.getCategory().getId().equals(category.getId()));
        if (alreadyLimited) {
            throw new ConflictException(
                    "La categoría '%s' ya tiene límite en este presupuesto.".formatted(category.getName()));
        }

        BudgetCategoryLimit limit = BudgetCategoryLimit.builder()
                .category(category)
                .limitAmount(request.limitAmount())
                .alertThresholdPercent(request.alertThresholdPercent())
                .build();

        budget.addLimit(limit);
        budgetRepository.flush();
        return limit;
    }

    @Override
    @Transactional
    public BudgetCategoryLimit updateLimit(UUID userId, UUID budgetId, UUID limitId, CategoryLimitRequest request) {
        Budget budget = getById(userId, budgetId);
        BudgetCategoryLimit limit = findLimit(budget, limitId);
        Category category = requireExpenseCategory(userId, request.categoryId());

        boolean movingToTakenCategory = !limit.getCategory().getId().equals(category.getId())
                && budget.getCategoryLimits().stream()
                        .anyMatch(l -> !l.getId().equals(limitId) && l.getCategory().getId().equals(category.getId()));
        if (movingToTakenCategory) {
            throw new ConflictException(
                    "La categoría '%s' ya tiene límite en este presupuesto.".formatted(category.getName()));
        }

        limit.setCategory(category);
        limit.setLimitAmount(request.limitAmount());
        limit.setAlertThresholdPercent(request.alertThresholdPercent());
        return limit;
    }

    @Override
    @Transactional
    public void removeLimit(UUID userId, UUID budgetId, UUID limitId) {
        Budget budget = getById(userId, budgetId);
        budget.removeLimit(findLimit(budget, limitId));
    }

    @Override
    public Optional<BudgetTrackingResponse> findTracking(UUID userId, YearMonth period) {
        return budgetRepository
                .findByUserIdAndPeriodWithLimits(userId, PeriodUtils.toPeriodStart(period))
                .map(budget -> buildTracking(userId, budget, period));
    }

    @Override
    public BudgetTrackingResponse tracking(UUID userId, YearMonth period) {
        return buildTracking(userId, getByPeriod(userId, period), period);
    }

    private BudgetTrackingResponse buildTracking(UUID userId, Budget budget, YearMonth period) {
        LocalDate from = PeriodUtils.toPeriodStart(period);
        LocalDate to = PeriodUtils.toPeriodEnd(period);

        Map<UUID, CategorySpending> spending = transactionService.spendingByCategory(userId, TransactionType.EXPENSE,
                from, to);
        Map<UUID, BigDecimal> committed = committedByCategory(userId, from, to);

        List<BudgetTrackingResponse.CategoryTracking> categories = new ArrayList<>();
        BigDecimal budgetedSpending = BigDecimal.ZERO;

        for (BudgetCategoryLimit limit : budget.getCategoryLimits()) {
            CategorySpending found = spending.get(limit.getCategory().getId());

            BigDecimal spent = found != null ? found.total() : BigDecimal.ZERO;
            long count = found != null ? found.count() : 0;

            budgetedSpending = budgetedSpending.add(spent);

            categories.add(new BudgetTrackingResponse.CategoryTracking(
                    limit.getCategory().getId(),
                    limit.getCategory().getName(),
                    limit.getCategory().getIcon(),
                    limit.getCategory().getColor(),
                    limit.getLimitAmount(),
                    spent,
                    committed.getOrDefault(limit.getCategory().getId(), BigDecimal.ZERO),
                    limit.getLimitAmount().subtract(spent),
                    percentOf(spent, limit.getLimitAmount()),
                    count,
                    BudgetStatus.of(spent, limit.getLimitAmount(), limit.getAlertThresholdPercent()),
                    limit.getAlertThresholdPercent()));
        }

        BigDecimal totalSpending = spending.values().stream()
                .map(CategorySpending::total)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal unbudgeted = totalSpending.subtract(budgetedSpending);

        return new BudgetTrackingResponse(
                period.getYear(),
                period.getMonthValue(),
                from,
                to,
                elapsedDays(userId, period, from, to),
                (int) ChronoUnit.DAYS.between(from, to) + 1,
                overallTracking(budget, totalSpending, sum(committed.values())),
                categories,
                unbudgeted);
    }

    private Map<UUID, BigDecimal> committedByCategory(UUID userId, LocalDate from, LocalDate to) {
        Map<UUID, BigDecimal> byCategory = new HashMap<>();
        for (RecurringTransaction rule : recurringRepository.findActiveExpensesDueBy(userId, to)) {
            int times = rule.occurrencesBetween(from, to);
            if (times == 0) {
                continue;
            }
            byCategory.merge(rule.getCategory().getId(),
                    rule.getAmount().multiply(BigDecimal.valueOf(times)),
                    BigDecimal::add);
        }
        return byCategory;
    }

    private BigDecimal sum(Collection<BigDecimal> values) {
        return values.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BudgetTrackingResponse.OverallTracking overallTracking(
            Budget budget, BigDecimal totalSpending, BigDecimal totalCommitted) {
        if (budget.getTotalLimit() == null) {
            return null;
        }
        return new BudgetTrackingResponse.OverallTracking(
                budget.getTotalLimit(),
                totalSpending,
                totalCommitted,
                budget.getTotalLimit().subtract(totalSpending),
                percentOf(totalSpending, budget.getTotalLimit()),
                BudgetStatus.of(totalSpending, budget.getTotalLimit(), (short) 80));
    }

    private int elapsedDays(UUID userId, YearMonth period, LocalDate from, LocalDate to) {
        ZoneId zone = userService.getPreferences(userId).zoneId();
        LocalDate today = PeriodUtils.today(zone);

        if (today.isBefore(from)) {
            return 0;
        }
        if (today.isAfter(to)) {
            return (int) ChronoUnit.DAYS.between(from, to) + 1;
        }
        return (int) ChronoUnit.DAYS.between(from, today) + 1;
    }

    @Override
    @Transactional
    public Budget copyFrom(UUID userId, UUID budgetId, YearMonth sourcePeriod) {
        Budget target = getById(userId, budgetId);
        Budget source = getByPeriod(userId, sourcePeriod);

        if (target.getId().equals(source.getId())) {
            throw new BusinessRuleException("No se puede copiar un presupuesto sobre sí mismo");
        }
        if (!target.getCategoryLimits().isEmpty()) {
            throw new BusinessRuleException(
                    "El presupuesto de %s ya tiene límites. Bórralos antes de copiar los de otro mes."
                            .formatted(target.yearMonth()));
        }

        if (target.getTotalLimit() == null) {
            target.setTotalLimit(source.getTotalLimit());
        }

        for (BudgetCategoryLimit sourceLimit : source.getCategoryLimits()) {
            if (sourceLimit.getCategory().isArchived()) {
                log.debug("Se omite el límite de la categoría archivada {}", sourceLimit.getCategory().getName());
                continue;
            }
            target.addLimit(BudgetCategoryLimit.builder()
                    .category(sourceLimit.getCategory())
                    .limitAmount(sourceLimit.getLimitAmount())
                    .alertThresholdPercent(sourceLimit.getAlertThresholdPercent())
                    .build());
        }

        budgetRepository.flush();
        return target;
    }

    @Override
    @Transactional
    public Budget syncFromPlan(UUID userId, YearMonth period) {
        MonthlyPlan plan = planService.getByPeriod(userId, period);
        LocalDate periodStart = PeriodUtils.toPeriodStart(period);

        Budget budget = budgetRepository.findByUserIdAndPeriodWithLimits(userId, periodStart)
                .orElseGet(() -> budgetRepository.save(Budget.builder()
                        .user(userService.getById(userId))
                        .period(periodStart)
                        .notes("Generado desde la planificación de %s".formatted(period))
                        .build()));

        budget.setTotalLimit(plan.getExpectedExpense().signum() > 0 ? plan.getExpectedExpense() : null);

        Map<UUID, MonthlyPlanItem> expected = new LinkedHashMap<>();
        for (MonthlyPlanItem item : plan.getItems()) {
            if (item.getType() == TransactionType.EXPENSE && !item.getCategory().isArchived()) {
                expected.put(item.getCategory().getId(), item);
            }
        }

        List<BudgetCategoryLimit> obsolete = new ArrayList<>();
        for (BudgetCategoryLimit limit : budget.getCategoryLimits()) {
            MonthlyPlanItem item = expected.remove(limit.getCategory().getId());
            if (item == null) {
                obsolete.add(limit);
            } else {
                limit.setLimitAmount(item.getExpectedAmount());
            }
        }
        obsolete.forEach(budget::removeLimit);

        for (MonthlyPlanItem item : expected.values()) {
            budget.addLimit(BudgetCategoryLimit.builder()
                    .category(item.getCategory())
                    .limitAmount(item.getExpectedAmount())
                    .alertThresholdPercent((short) 80)
                    .build());
        }

        budgetRepository.flush();
        log.info("Presupuesto de {} sincronizado desde el plan, con {} límites", period,
                budget.getCategoryLimits().size());
        return budget;
    }

    @Override
    public List<String> warningsFor(Budget budget) {
        List<String> warnings = new ArrayList<>();

        if (budget.getTotalLimit() != null) {
            BigDecimal sumOfLimits = budget.sumOfCategoryLimits();
            if (sumOfLimits.compareTo(budget.getTotalLimit()) > 0) {
                warnings.add("Los límites por categoría suman %s, más que el tope general de %s."
                        .formatted(MoneyFormat.cop(sumOfLimits), MoneyFormat.cop(budget.getTotalLimit())));
            }
        }
        return warnings;
    }

    private Category requireExpenseCategory(UUID userId, UUID categoryId) {
        Category category = categoryService.get(userId, categoryId);

        if (category.getType() != TransactionType.EXPENSE) {
            throw new BusinessRuleException(
                    "'%s' es una categoría de ingreso: no se le puede poner límite de gasto."
                            .formatted(category.getName()));
        }
        if (category.isArchived()) {
            throw new BusinessRuleException(
                    "La categoría '%s' está archivada.".formatted(category.getName()));
        }
        return category;
    }

    private BudgetCategoryLimit findLimit(Budget budget, UUID limitId) {
        return budget.getCategoryLimits().stream()
                .filter(l -> l.getId().equals(limitId))
                .findFirst()
                .orElseThrow(() -> ResourceNotFoundException.of("Límite", limitId));
    }

    private BigDecimal percentOf(BigDecimal value, BigDecimal base) {
        if (base == null || base.signum() == 0) {
            return BigDecimal.ZERO;
        }
        return value.multiply(BigDecimal.valueOf(100)).divide(base, 2, RoundingMode.HALF_UP);
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
