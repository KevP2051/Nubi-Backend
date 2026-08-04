package com.numi.common.enums;

import java.time.temporal.ChronoUnit;

public enum Frequency {

    WEEKLY(ChronoUnit.WEEKS, 1),
    MONTHLY(ChronoUnit.MONTHS, 1),
    QUARTERLY(ChronoUnit.MONTHS, 3),
    SEMIANNUAL(ChronoUnit.MONTHS, 6),
    ANNUAL(ChronoUnit.MONTHS, 12);

    private final ChronoUnit unit;
    private final int multiplier;

    Frequency(ChronoUnit unit, int multiplier) {
        this.unit = unit;
        this.multiplier = multiplier;
    }

    public ChronoUnit unit() {
        return unit;
    }

    public int multiplier() {
        return multiplier;
    }

    public boolean isMonthBased() {
        return unit == ChronoUnit.MONTHS;
    }
}
