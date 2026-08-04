package com.numi.common.util;

import com.numi.modules.user.entity.WeekStartDay;

import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;

public record DateRangeUtils(LocalDate start, LocalDate end) {

    public static DateRangeUtils weekOf(LocalDate reference, WeekStartDay weekStart) {
        LocalDate start = reference.with(TemporalAdjusters.previousOrSame(weekStart.toDayOfWeek()));
        return new DateRangeUtils(start, start.plusDays(6));
    }

    public static DateRangeUtils previousWeekOf(LocalDate reference, WeekStartDay weekStart) {
        return weekOf(reference.minusWeeks(1), weekStart);
    }

    public long days() {
        return java.time.temporal.ChronoUnit.DAYS.between(start, end) + 1;
    }

    public boolean contains(LocalDate date) {
        return !date.isBefore(start) && !date.isAfter(end);
    }
}
