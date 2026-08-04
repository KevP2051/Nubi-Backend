package com.numi.modules.report.service;

import com.numi.common.enums.TransactionType;
import com.numi.common.exception.BusinessRuleException;
import com.numi.common.util.PeriodUtils;
import com.numi.modules.dashboard.repository.query.CategoryTotal;
import com.numi.modules.dashboard.repository.query.DashboardQueryRepository;
import com.numi.modules.report.dto.Granularity;
import com.numi.modules.report.dto.ReportDtos;
import com.numi.modules.report.repository.query.ReportQueryRepository;
import com.numi.modules.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class ReportServiceImpl implements ReportService {

    private static final long MAX_RANGE_DAYS = 366L * 5;

    private static final int MAX_COMPARISON_MONTHS = 24;

    private final ReportQueryRepository reportRepository;
    private final DashboardQueryRepository dashboardRepository;
    private final UserService userService;

    @Override
    public ReportDtos.CategoryBreakdown categoryBreakdown(UUID userId, TransactionType type,
            LocalDate from, LocalDate to) {
        validateRange(from, to);

        List<CategoryTotal> totals = dashboardRepository.totalsByCategory(userId, type, from, to);

        BigDecimal grandTotal = totals.stream()
                .map(CategoryTotal::total)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<ReportDtos.CategorySlice> slices = totals.stream()
                .map(c -> new ReportDtos.CategorySlice(
                        c.categoryId(), c.categoryName(), c.categoryIcon(), c.categoryColor(),
                        c.total(),
                        percentOf(c.total(), grandTotal),
                        c.count(),
                        c.count() > 0
                                ? c.total().divide(BigDecimal.valueOf(c.count()), 2, RoundingMode.HALF_UP)
                                : BigDecimal.ZERO))
                .toList();

        return new ReportDtos.CategoryBreakdown(from, to, type, grandTotal, slices);
    }

    @Override
    public ReportDtos.BalanceEvolution balanceEvolution(UUID userId, LocalDate from, LocalDate to,
            Granularity granularity) {
        validateRange(from, to);

        BigDecimal opening = reportRepository.balanceBefore(userId, from);

        List<Object[]> rows = reportRepository.timeSeriesRaw(userId, granularity.sqlUnit(), from, to);

        List<ReportDtos.BalancePoint> points = new ArrayList<>();
        BigDecimal running = opening;

        for (Object[] row : rows) {
            LocalDate bucket = toLocalDate(row[0]);
            BigDecimal income = toBigDecimal(row[1]);
            BigDecimal expense = toBigDecimal(row[2]);
            BigDecimal net = income.subtract(expense);

            running = running.add(net);

            points.add(new ReportDtos.BalancePoint(
                    bucket, income, expense, net, running, ((Number) row[3]).longValue()));
        }

        return new ReportDtos.BalanceEvolution(from, to, granularity, opening, points);
    }

    @Override
    public ReportDtos.MonthlyComparison monthlyComparison(UUID userId, int year, Integer months) {
        int count = months != null ? months : 12;

        if (count < 1 || count > MAX_COMPARISON_MONTHS) {
            throw new BusinessRuleException(
                    "El número de meses debe estar entre 1 y %d".formatted(MAX_COMPARISON_MONTHS));
        }

        YearMonth end = YearMonth.of(year, 12);
        List<ReportDtos.MonthSummary> summaries = new ArrayList<>();

        for (int i = count - 1; i >= 0; i--) {
            YearMonth period = end.minusMonths(i);
            var totals = dashboardRepository.totalsBetween(
                    userId, PeriodUtils.toPeriodStart(period), PeriodUtils.toPeriodEnd(period));

            summaries.add(new ReportDtos.MonthSummary(
                    period.getYear(), period.getMonthValue(), period.toString(),
                    totals.income(), totals.expense(), totals.net(), totals.count()));
        }

        return new ReportDtos.MonthlyComparison(summaries, averagesOf(summaries));
    }

    private ReportDtos.Averages averagesOf(List<ReportDtos.MonthSummary> months) {
        if (months.isEmpty()) {
            return new ReportDtos.Averages(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, null);
        }

        BigDecimal divisor = BigDecimal.valueOf(months.size());
        BigDecimal income = sum(months, ReportDtos.MonthSummary::income).divide(divisor, 2, RoundingMode.HALF_UP);
        BigDecimal expense = sum(months, ReportDtos.MonthSummary::expense).divide(divisor, 2, RoundingMode.HALF_UP);

        BigDecimal savingsRate = income.signum() == 0
                ? null
                : income.subtract(expense).multiply(BigDecimal.valueOf(100))
                        .divide(income, 2, RoundingMode.HALF_UP);

        return new ReportDtos.Averages(income, expense, income.subtract(expense), savingsRate);
    }

    @Override
    public ReportDtos.Trend trend(UUID userId, TransactionType type, int months) {
        if (months < 2 || months > MAX_COMPARISON_MONTHS) {
            // Menos de 2 puntos no es una tendencia, es un dato suelto.
            throw new BusinessRuleException(
                    "La tendencia necesita entre 2 y %d meses".formatted(MAX_COMPARISON_MONTHS));
        }

        YearMonth end = PeriodUtils.currentPeriod(userService.getPreferences(userId).zoneId());
        List<ReportDtos.TrendPoint> points = new ArrayList<>();

        for (int i = months - 1; i >= 0; i--) {
            YearMonth period = end.minusMonths(i);
            var totals = dashboardRepository.totalsBetween(
                    userId, PeriodUtils.toPeriodStart(period), PeriodUtils.toPeriodEnd(period));

            points.add(new ReportDtos.TrendPoint(
                    PeriodUtils.toPeriodStart(period),
                    period.toString(),
                    type == TransactionType.INCOME ? totals.income() : totals.expense()));
        }

        BigDecimal average = points.stream()
                .map(ReportDtos.TrendPoint::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(points.size()), 2, RoundingMode.HALF_UP);

        return buildTrend(type, points, average);
    }

    private ReportDtos.Trend buildTrend(TransactionType type, List<ReportDtos.TrendPoint> points,
            BigDecimal average) {
        int half = points.size() / 2;

        BigDecimal firstHalf = averageOf(points.subList(0, half));
        BigDecimal secondHalf = averageOf(points.subList(half, points.size()));

        String direction;
        BigDecimal changePercent = null;

        if (firstHalf.signum() == 0) {
            direction = secondHalf.signum() > 0 ? "RISING" : "STABLE";
        } else {
            changePercent = secondHalf.subtract(firstHalf)
                    .multiply(BigDecimal.valueOf(100))
                    .divide(firstHalf, 2, RoundingMode.HALF_UP);
            direction = changePercent.abs().compareTo(BigDecimal.valueOf(5)) < 0
                    ? "STABLE"
                    : (changePercent.signum() > 0 ? "RISING" : "FALLING");
        }

        return new ReportDtos.Trend(type, Granularity.MONTH, points, average, direction, changePercent);
    }

    private BigDecimal averageOf(List<ReportDtos.TrendPoint> points) {
        if (points.isEmpty()) {
            return BigDecimal.ZERO;
        }
        return points.stream()
                .map(ReportDtos.TrendPoint::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(points.size()), 4, RoundingMode.HALF_UP);
    }

    private void validateRange(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw new BusinessRuleException("'from' y 'to' son obligatorios");
        }
        if (from.isAfter(to)) {
            throw new BusinessRuleException("La fecha 'from' no puede ser posterior a 'to'");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
            throw new BusinessRuleException(
                    "El rango no puede superar los %d días. Acota las fechas.".formatted(MAX_RANGE_DAYS));
        }
    }

    private BigDecimal sum(List<ReportDtos.MonthSummary> months,
            java.util.function.Function<ReportDtos.MonthSummary, BigDecimal> field) {
        return months.stream().map(field).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal percentOf(BigDecimal value, BigDecimal base) {
        if (base == null || base.signum() == 0) {
            return BigDecimal.ZERO;
        }
        return value.multiply(BigDecimal.valueOf(100)).divide(base, 2, RoundingMode.HALF_UP);
    }

    private LocalDate toLocalDate(Object value) {
        if (value instanceof Date sqlDate) {
            return sqlDate.toLocalDate();
        }
        if (value instanceof LocalDate localDate) {
            return localDate;
        }
        throw new IllegalStateException("Tipo de fecha inesperado: " + value.getClass());
    }

    private BigDecimal toBigDecimal(Object value) {
        return value instanceof BigDecimal decimal ? decimal : new BigDecimal(value.toString());
    }
}
