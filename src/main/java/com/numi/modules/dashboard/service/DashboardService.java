package com.numi.modules.dashboard.service;

import com.numi.common.enums.TransactionType;
import com.numi.modules.dashboard.dto.DashboardResponse;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface DashboardService {

    DashboardResponse overview(UUID userId);

    DashboardResponse.BalanceSummary balance(UUID userId);

    DashboardResponse.PeriodSummary monthlySummary(UUID userId, int year, int month);

    DashboardResponse.WeeklySummary weeklySummary(UUID userId);

    List<DashboardResponse.CategorySpendingItem> spendingByCategory(
            UUID userId, TransactionType type, LocalDate from, LocalDate to, Integer limit);

    List<DashboardResponse.UpcomingItem> upcoming(UUID userId, int days);

    List<DashboardResponse.RecentTransaction> recentActivity(UUID userId, int limit);
}
