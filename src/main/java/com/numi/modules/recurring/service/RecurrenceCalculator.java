package com.numi.modules.recurring.service;

import com.numi.common.enums.Frequency;

import java.time.LocalDate;
import java.time.YearMonth;

public final class RecurrenceCalculator {

    private RecurrenceCalculator() {
    }

    /**
     * La ocurrencia n-ésima de una regla.
     *
     * @param startDate     primera ocurrencia (la n.º 0)
     * @param frequency     cada cuánto
     * @param intervalCount multiplicador de la frecuencia
     * @param index         0 = la primera, 1 = la siguiente...
     */
    public static LocalDate occurrenceAt(LocalDate startDate, Frequency frequency, int intervalCount, int index) {
        if (index < 0) {
            throw new IllegalArgumentException("El índice de ocurrencia no puede ser negativo: " + index);
        }
        if (index == 0) {
            return startDate;
        }

        long steps = (long) index * intervalCount * frequency.multiplier();

        if (!frequency.isMonthBased()) {
            return startDate.plusWeeks(steps);
        }
        return addMonthsPreservingDay(startDate, steps);
    }

    private static LocalDate addMonthsPreservingDay(LocalDate origin, long months) {
        YearMonth targetMonth = YearMonth.from(origin).plusMonths(months);

        int day = Math.min(origin.getDayOfMonth(), targetMonth.lengthOfMonth());

        return targetMonth.atDay(day);
    }

    /**
     * Primera ocurrencia estrictamente posterior a {@code after}.
     * <p>
     * Se calcula por iteración desde el índice conocido y no con aritmética
     * directa: con el recorte de día, "cuántos períodos van desde X" no es una
     * división limpia. Iterar sobre una fecha futura converge en pocos pasos.
     *
     * @param fromIndex índice de la última ocurrencia conocida
     * @return la siguiente, o null si la regla ya se agotó
     */
    public static LocalDate nextAfter(LocalDate startDate, Frequency frequency, int intervalCount,
            int fromIndex, LocalDate after,
            LocalDate endDate, Integer maxOccurrences) {

        int index = fromIndex;

        while (true) {
            index++;

            if (maxOccurrences != null && index >= maxOccurrences) {
                return null; // se acabaron las ocurrencias permitidas
            }

            LocalDate candidate = occurrenceAt(startDate, frequency, intervalCount, index);

            if (endDate != null && candidate.isAfter(endDate)) {
                return null; // la regla ya terminó
            }
            if (candidate.isAfter(after)) {
                return candidate;
            }
        }
    }

    public static LocalDate firstOccurrence(LocalDate startDate, LocalDate endDate, Integer maxOccurrences) {
        if (maxOccurrences != null && maxOccurrences < 1) {
            return null;
        }
        if (endDate != null && startDate.isAfter(endDate)) {
            return null;
        }
        return startDate;
    }
}
