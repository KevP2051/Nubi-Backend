package com.numi.common.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class MoneyFormatTest {

    @Test
    @DisplayName("Formatea COP con separador de miles y sin decimales")
    void formatsCop() {
        assertThat(MoneyFormat.cop(new BigDecimal("2500000.00"))).isEqualTo("$2.500.000");
        assertThat(MoneyFormat.cop(new BigDecimal("0"))).isEqualTo("$0");
        assertThat(MoneyFormat.cop(new BigDecimal("999"))).isEqualTo("$999");
    }

    @Test
    @DisplayName("Los negativos llevan el signo delante del símbolo")
    void formatsNegatives() {
        assertThat(MoneyFormat.cop(new BigDecimal("-1000"))).isEqualTo("-$1.000");
    }

    @Test
    @DisplayName("Redondea a peso entero en vez de arrastrar decimales")
    void roundsToWholePesos() {
        assertThat(MoneyFormat.cop(new BigDecimal("1234.56"))).isEqualTo("$1.235");
    }

    @Test
    @DisplayName("Un importe nulo no revienta el mensaje")
    void handlesNull() {
        assertThat(MoneyFormat.cop(null)).isEqualTo("$0");
        assertThat(MoneyFormat.percent(null)).isEqualTo("0%");
    }

    @Test
    @DisplayName("Los porcentajes salen sin decimales de ruido")
    void formatsPercent() {
        assertThat(MoneyFormat.percent(new BigDecimal("82.40"))).isEqualTo("82%");
        assertThat(MoneyFormat.percent(new BigDecimal("99.50"))).isEqualTo("100%");
    }
}
