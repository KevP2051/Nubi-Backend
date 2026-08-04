package com.numi.modules.report.service;

import com.numi.common.enums.TransactionType;
import com.numi.modules.report.dto.Granularity;
import com.numi.modules.report.dto.ReportDtos;

import java.time.LocalDate;
import java.util.UUID;

public interface ReportService {

    ReportDtos.CategoryBreakdown categoryBreakdown(UUID userId, TransactionType type,
                                                   LocalDate from, LocalDate to);

    ReportDtos.BalanceEvolution balanceEvolution(UUID userId, LocalDate from, LocalDate to,
                                                 Granularity granularity);

    ReportDtos.MonthlyComparison monthlyComparison(UUID userId, int year, Integer months);

    ReportDtos.Trend trend(UUID userId, TransactionType type, int months);
}
