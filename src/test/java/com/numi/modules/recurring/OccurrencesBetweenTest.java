package com.numi.modules.recurring;

import com.numi.common.enums.Frequency;
import com.numi.modules.recurring.entity.RecurringTransaction;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Test unitario: cuántas veces vencerá una regla dentro del mes es lo único que
 * decide el "dinero comprometido" del presupuesto, y es la parte fácil de
 * equivocar (semanales que caen cuatro o cinco veces, reglas que ya vencieron,
 * reglas que terminan a mitad del mes).
 */
class OccurrencesBetweenTest {

    private static final LocalDate FROM = LocalDate.of(2026, 3, 1);
    private static final LocalDate TO = LocalDate.of(2026, 3, 31);

    private RecurringTransaction rule(Frequency frequency, int interval, LocalDate next) {
        RecurringTransaction r = new RecurringTransaction();
        r.setActive(true);
        r.setFrequency(frequency);
        r.setIntervalCount((short) interval);
        r.setNextOccurrenceDate(next);
        return r;
    }

    @Test
    @DisplayName("una mensual dentro del mes cuenta una vez")
    void monthlyCountsOnce() {
        assertThat(rule(Frequency.MONTHLY, 1, LocalDate.of(2026, 3, 5))
                .occurrencesBetween(FROM, TO)).isEqualTo(1);
    }

    @Test
    @DisplayName("una mensual que vence el mes siguiente no cuenta")
    void monthlyOutsideWindow() {
        assertThat(rule(Frequency.MONTHLY, 1, LocalDate.of(2026, 4, 5))
                .occurrencesBetween(FROM, TO)).isZero();
    }

    @Test
    @DisplayName("una semanal cuenta cada vencimiento que queda del mes")
    void weeklyCountsEachDueDate() {
        // 5, 12, 19 y 26 de marzo.
        assertThat(rule(Frequency.WEEKLY, 1, LocalDate.of(2026, 3, 5))
                .occurrencesBetween(FROM, TO)).isEqualTo(4);
    }

    @Test
    @DisplayName("una quincenal cuenta la mitad de veces que una semanal")
    void biweeklyCountsHalf() {
        // 5 y 19 de marzo.
        assertThat(rule(Frequency.WEEKLY, 2, LocalDate.of(2026, 3, 5))
                .occurrencesBetween(FROM, TO)).isEqualTo(2);
    }

    @Test
    @DisplayName("solo cuenta desde el próximo vencimiento: lo ya generado está en el gasto real")
    void countsOnlyFromNextOccurrence() {
        // A 20 de marzo solo quedan el 26.
        assertThat(rule(Frequency.WEEKLY, 1, LocalDate.of(2026, 3, 26))
                .occurrencesBetween(FROM, TO)).isEqualTo(1);
    }

    @Test
    @DisplayName("una regla que termina a mitad de mes deja de contar ahí")
    void stopsAtEndDate() {
        RecurringTransaction r = rule(Frequency.WEEKLY, 1, LocalDate.of(2026, 3, 5));
        r.setEndDate(LocalDate.of(2026, 3, 15));   // 5 y 12
        assertThat(r.occurrencesBetween(FROM, TO)).isEqualTo(2);
    }

    @Test
    @DisplayName("una regla inactiva o agotada no compromete nada")
    void inactiveOrExhaustedCountsZero() {
        RecurringTransaction inactive = rule(Frequency.MONTHLY, 1, LocalDate.of(2026, 3, 5));
        inactive.setActive(false);
        assertThat(inactive.occurrencesBetween(FROM, TO)).isZero();

        assertThat(rule(Frequency.MONTHLY, 1, null).occurrencesBetween(FROM, TO)).isZero();
    }
}
