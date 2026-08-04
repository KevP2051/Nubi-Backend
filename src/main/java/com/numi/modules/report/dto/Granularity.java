package com.numi.modules.report.dto;

public enum Granularity {

    DAY("day"),
    WEEK("week"),
    MONTH("month");

    private final String sqlUnit;

    Granularity(String sqlUnit) {
        this.sqlUnit = sqlUnit;
    }

    public String sqlUnit() {
        return sqlUnit;
    }
}
