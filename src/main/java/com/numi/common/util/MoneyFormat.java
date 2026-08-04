package com.numi.common.util;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

public final class MoneyFormat {

    private MoneyFormat() {
    }

    public static String cop(BigDecimal amount) {
        if (amount == null) {
            return "$0";
        }
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.ROOT);
        symbols.setGroupingSeparator('.');
        return new DecimalFormat("'$'#,##0", symbols).format(amount);
    }

    public static String percent(BigDecimal value) {
        if (value == null) {
            return "0%";
        }
        return value.setScale(0, java.math.RoundingMode.HALF_UP).toPlainString() + "%";
    }
}
