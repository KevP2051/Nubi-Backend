package com.numi.modules.dashboard.service;

import com.numi.common.enums.TransactionType;
import com.numi.common.exception.BusinessRuleException;
import com.numi.common.util.DateRangeUtils;
import com.numi.common.util.PeriodUtils;
import com.numi.modules.budget.dto.BudgetStatus;
import com.numi.modules.budget.dto.BudgetTrackingResponse;
import com.numi.modules.budget.service.BudgetService;
import com.numi.modules.dashboard.dto.DashboardResponse;
import com.numi.modules.dashboard.repository.query.CategoryTotal;
import com.numi.modules.dashboard.repository.query.DashboardQueryRepository;
import com.numi.modules.dashboard.repository.query.PeriodTotals;
import com.numi.modules.notification.service.NotificationService;
import com.numi.modules.recurring.entity.RecurringTransaction;
import com.numi.modules.recurring.service.RecurringService;
import com.numi.modules.savings.entity.GoalStatus;
import com.numi.modules.savings.entity.SavingsGoal;
import com.numi.modules.savings.service.SavingsService;
import com.numi.modules.user.entity.UserPreferences;
import com.numi.modules.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class DashboardServiceImpl implements DashboardService {

    private static final int TOP_CATEGORIES = 5;
    private static final int RECENT_ACTIVITY_LIMIT = 10;
    private static final int UPCOMING_DAYS = 30;

    private final DashboardQueryRepository queryRepository;
    private final UserService userService;
    private final BudgetService budgetService;
    private final SavingsService savingsService;
    private final RecurringService recurringService;
    private final NotificationService notificationService;

    @Override
    public DashboardResponse overview(UUID userId) {
        UserPreferences prefs = userService.getPreferences(userId);
        ZoneId zone = prefs.zoneId();
        LocalDate today = PeriodUtils.today(zone);
        YearMonth currentMonth = YearMonth.from(today);

        return new DashboardResponse(
                today,
                prefs.getCurrency(),
                balance(userId, today),
                monthlySummary(userId, currentMonth),
                weeklySummary(userId, today, prefs),
                topExpenseCategories(userId, currentMonth),
                budgetProgress(userId, currentMonth),
                goalProgress(userId),
                upcomingItems(userId, today, UPCOMING_DAYS),
                recurringService.pendingOccurrences(userId).size(),
                recentActivity(userId, RECENT_ACTIVITY_LIMIT),
                notificationService.countUnread(userId));
    }

    @Override
    public DashboardResponse.BalanceSummary balance(UUID userId) {
        return balance(userId, PeriodUtils.today(userZone(userId)));
    }

    private DashboardResponse.BalanceSummary balance(UUID userId, LocalDate today) {
        BigDecimal current = queryRepository.currentBalance(userId, today);
        BigDecimal all = queryRepository.currentBalance(userId, LocalDate.of(9999, 12, 31));
        BigDecimal scheduled = all.subtract(current);

        return new DashboardResponse.BalanceSummary(current, scheduled, all);
    }

    @Override
    public DashboardResponse.PeriodSummary monthlySummary(UUID userId, int year, int month) {
        return monthlySummary(userId, PeriodUtils.parse(year, month));
    }

    private DashboardResponse.PeriodSummary monthlySummary(UUID userId, YearMonth period) {
        LocalDate from = PeriodUtils.toPeriodStart(period);
        LocalDate to = PeriodUtils.toPeriodEnd(period);

        PeriodTotals current = queryRepository.totalsBetween(userId, from, to);

        YearMonth previous = period.minusMonths(1);
        PeriodTotals prior = queryRepository.totalsBetween(
                userId, PeriodUtils.toPeriodStart(previous), PeriodUtils.toPeriodEnd(previous));

        return new DashboardResponse.PeriodSummary(
                from, to,
                current.income(), current.expense(), current.net(), current.count(),
                comparison(current, prior));
    }

    @Override
    public DashboardResponse.WeeklySummary weeklySummary(UUID userId) {
        UserPreferences prefs = userService.getPreferences(userId);
        return weeklySummary(userId, PeriodUtils.today(prefs.zoneId()), prefs);
    }

    private DashboardResponse.WeeklySummary weeklySummary(UUID userId, LocalDate today, UserPreferences prefs) {
        DateRangeUtils week = DateRangeUtils.weekOf(today, prefs.getWeekStartDay());
        DateRangeUtils previousWeek = DateRangeUtils.previousWeekOf(today, prefs.getWeekStartDay());

        PeriodTotals current = queryRepository.totalsBetween(userId, week.start(), week.end());
        PeriodTotals prior = queryRepository.totalsBetween(userId, previousWeek.start(), previousWeek.end());

        return new DashboardResponse.WeeklySummary(
                week.start(), week.end(),
                current.income(), current.expense(), current.net(), current.count(),
                comparison(current, prior));
    }

    private DashboardResponse.Comparison comparison(PeriodTotals current, PeriodTotals prior) {
        return new DashboardResponse.Comparison(
                prior.income(),
                prior.expense(),
                changePercent(current.income(), prior.income()),
                changePercent(current.expense(), prior.expense()));
    }

    private BigDecimal changePercent(BigDecimal current, BigDecimal previous) {
        if (previous == null || previous.signum() == 0) {
            return null;
        }
        return current.subtract(previous)
                .multiply(BigDecimal.valueOf(100))
                .divide(previous, 2, RoundingMode.HALF_UP);
    }

    @Override
    public List<DashboardResponse.CategorySpendingItem> spendingByCategory(
            UUID userId, TransactionType type, LocalDate from, LocalDate to, Integer limit) {

        if (from == null || to == null) {
            YearMonth current = PeriodUtils.currentPeriod(userZone(userId));
            from = from != null ? from : PeriodUtils.toPeriodStart(current);
            to = to != null ? to : PeriodUtils.toPeriodEnd(current);
        }
        if (from.isAfter(to)) {
            throw new BusinessRuleException("La fecha 'from' no puede ser posterior a 'to'");
        }

        return toCategoryItems(
                queryRepository.totalsByCategory(userId, type != null ? type : TransactionType.EXPENSE, from, to),
                limit);
    }

    private List<DashboardResponse.CategorySpendingItem> topExpenseCategories(UUID userId, YearMonth period) {
        return toCategoryItems(
                queryRepository.totalsByCategory(userId, TransactionType.EXPENSE,
                        PeriodUtils.toPeriodStart(period), PeriodUtils.toPeriodEnd(period)),
                TOP_CATEGORIES);
    }

    private List<DashboardResponse.CategorySpendingItem> toCategoryItems(List<CategoryTotal> totals, Integer limit) {
        BigDecimal grandTotal = totals.stream()
                .map(CategoryTotal::total)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return totals.stream()
                .limit(limit != null ? limit : Long.MAX_VALUE)
                .map(c -> new DashboardResponse.CategorySpendingItem(
                        c.categoryId(), c.categoryName(), c.categoryIcon(), c.categoryColor(),
                        c.total(), percentOf(c.total(), grandTotal), c.count()))
                .toList();
    }

    /**
     * @return null si el mes no tiene presupuesto. No es un error: la mayoría de
     *         usuarios no presupuesta, y el dashboard tiene que cargar igual.
     */
    private DashboardResponse.BudgetProgress budgetProgress(UUID userId, YearMonth period) {
        return budgetService.findTracking(userId, period)
                .map(this::toBudgetProgress)
                .orElse(null);
    }

    private DashboardResponse.BudgetProgress toBudgetProgress(BudgetTrackingResponse tracking) {
        int exceeded = (int) tracking.categories().stream()
                .filter(c -> c.status() == BudgetStatus.EXCEEDED)
                .count();

        if (tracking.overall() == null) {
            return new DashboardResponse.BudgetProgress(
                    null, null, null, null,
                    exceeded > 0 ? BudgetStatus.EXCEEDED.name() : BudgetStatus.OK.name(),
                    exceeded);
        }

        return new DashboardResponse.BudgetProgress(
                tracking.overall().limitAmount(),
                tracking.overall().spent(),
                tracking.overall().remaining(),
                tracking.overall().usedPercent(),
                tracking.overall().status().name(),
                exceeded);
    }

    private List<DashboardResponse.GoalProgress> goalProgress(UUID userId) {
        List<SavingsGoal> goals = savingsService.list(userId, GoalStatus.ACTIVE);
        if (goals.isEmpty()) {
            return List.of();
        }

        Map<UUID, BigDecimal> balances = savingsService.balances(userId);

        return goals.stream()
                .map(g -> {
                    BigDecimal current = balances.getOrDefault(g.getId(), BigDecimal.ZERO);
                    return new DashboardResponse.GoalProgress(
                            g.getId(), g.getName(), g.getIcon(), g.getColor(),
                            g.getTargetAmount(), current,
                            percentOf(current, g.getTargetAmount()),
                            g.getTargetDate());
                })
                .toList();
    }

    @Override
    public List<DashboardResponse.UpcomingItem> upcoming(UUID userId, int days) {
        return upcomingItems(userId, PeriodUtils.today(userZone(userId)), days);
    }

    private List<DashboardResponse.UpcomingItem> upcomingItems(UUID userId, LocalDate today, int days) {
        return recurringService.upcoming(userId, days).stream()
                .map(r -> toUpcoming(r, today))
                .toList();
    }

    private DashboardResponse.UpcomingItem toUpcoming(RecurringTransaction rule, LocalDate today) {
        return new DashboardResponse.UpcomingItem(
                rule.getId(),
                rule.getDescription(),
                rule.getAmount(),
                rule.getCategory().getName(),
                rule.getCategory().getIcon(),
                rule.getCategory().getColor(),
                rule.getNextOccurrenceDate(),
                ChronoUnit.DAYS.between(today, rule.getNextOccurrenceDate()),
                rule.isAutoPost());
    }

    @Override
    public List<DashboardResponse.RecentTransaction> recentActivity(UUID userId, int limit) {
        return queryRepository.recentActivity(userId, PageRequest.of(0, limit)).stream()
                .map(t -> new DashboardResponse.RecentTransaction(
                        t.getId(),
                        t.getDescription(),
                        t.getAmount(),
                        t.getType().name(),
                        t.getCategory().getName(),
                        t.getCategory().getIcon(),
                        t.getCategory().getColor(),
                        t.getTransactionDate()))
                .toList();
    }

    private BigDecimal percentOf(BigDecimal value, BigDecimal base) {
        if (base == null || base.signum() == 0) {
            return BigDecimal.ZERO;
        }
        return value.multiply(BigDecimal.valueOf(100)).divide(base, 2, RoundingMode.HALF_UP);
    }

    private ZoneId userZone(UUID userId) {
        return userService.getPreferences(userId).zoneId();
    }
}
