package com.numi.common.util;

import com.numi.common.exception.BusinessRuleException;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;

public final class PeriodUtils {

    private PeriodUtils() {
    }

    public static LocalDate toPeriodStart(YearMonth month) {
        return month.atDay(1);
    }

    public static LocalDate toPeriodEnd(YearMonth month) {
        return month.atEndOfMonth();
    }

    public static YearMonth toYearMonth(LocalDate periodStart) {
        return YearMonth.from(periodStart);
    }

    public static YearMonth parse(int year, int month) {
        if (month < 1 || month > 12) {
            throw new BusinessRuleException("El mes debe estar entre 1 y 12, no " + month);
        }
        if (year < 1970 || year > 2200) {
            throw new BusinessRuleException("El año debe estar entre 1970 y 2200, no " + year);
        }
        return YearMonth.of(year, month);
    }

    public static YearMonth currentPeriod(ZoneId userZone) {
        return YearMonth.now(userZone);
    }

    public static LocalDate today(ZoneId userZone) {
        return LocalDate.now(userZone);
    }

    public static boolean isPast(YearMonth period, ZoneId userZone) {
        return period.isBefore(currentPeriod(userZone));
    }
}
