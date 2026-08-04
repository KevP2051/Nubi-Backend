package com.numi.modules.recurring;

import com.numi.common.enums.Frequency;
import com.numi.modules.recurring.service.RecurrenceCalculator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Test unitario: sin Spring ni Postgres, porque el calculador no depende de
 * nada. Es la lógica más fácil de romper del módulo y la más barata de probar.
 */
class RecurrenceCalculatorTest {

    @Nested
    @DisplayName("Recorte de día en meses cortos")
    class DayClamping {

        @ParameterizedTest(name = "31-ene + {0} mes(es) = {1}")
        @CsvSource({
                "0, 2026-01-31",
                "1, 2026-02-28",   // febrero no tiene 31: se recorta
                "2, 2026-03-31",   // marzo sí: se RECUPERA el día original
                "3, 2026-04-30",   // abril tiene 30: se recorta
                "4, 2026-05-31",   // mayo: recuperado otra vez
                "5, 2026-06-30",
                "6, 2026-07-31"
        })
        @DisplayName("el día original se recupera cuando el mes vuelve a tenerlo")
        void recoversOriginalDayAfterShortMonth(int index, String expected) {
            LocalDate result = RecurrenceCalculator.occurrenceAt(
                    LocalDate.of(2026, 1, 31), Frequency.MONTHLY, 1, index);

            // Esto es lo que se pierde si se encadenan plusMonths sobre el
            // resultado anterior: 28-feb + 1 mes daría 28-mar, no 31-mar, y el
            // día 31 quedaría perdido para siempre.
            assertThat(result).isEqualTo(LocalDate.parse(expected));
        }

        @Test
        @DisplayName("29 de febrero bisiesto -> 28 en los años normales")
        void handlesLeapDay() {
            LocalDate leapDay = LocalDate.of(2028, 2, 29);

            assertThat(RecurrenceCalculator.occurrenceAt(leapDay, Frequency.ANNUAL, 1, 1))
                    .isEqualTo(LocalDate.of(2029, 2, 28));

            // Y en el siguiente bisiesto vuelve el 29.
            assertThat(RecurrenceCalculator.occurrenceAt(leapDay, Frequency.ANNUAL, 1, 4))
                    .isEqualTo(LocalDate.of(2032, 2, 29));
        }

        @Test
        @DisplayName("nunca se salta un mes: el día 31 aparece en TODOS los meses")
        void neverSkipsAMonth() {
            LocalDate start = LocalDate.of(2026, 1, 31);

            // Una implementación ingenua que rechazara las fechas inexistentes
            // dejaría a febrero sin arriendo.
            for (int i = 0; i < 12; i++) {
                LocalDate occurrence = RecurrenceCalculator.occurrenceAt(start, Frequency.MONTHLY, 1, i);
                assertThat(occurrence.getMonthValue())
                        .as("la ocurrencia %d debe caer en el mes %d", i, i + 1)
                        .isEqualTo(i + 1);
            }
        }

        @Test
        @DisplayName("el día 15 no se recorta nunca")
        void safeDaysAreUntouched() {
            LocalDate start = LocalDate.of(2026, 1, 15);

            for (int i = 0; i < 12; i++) {
                assertThat(RecurrenceCalculator.occurrenceAt(start, Frequency.MONTHLY, 1, i).getDayOfMonth())
                        .isEqualTo(15);
            }
        }
    }

    @Nested
    @DisplayName("Frecuencias")
    class Frequencies {

        @Test
        @DisplayName("semanal suma 7 días exactos")
        void weekly() {
            LocalDate start = LocalDate.of(2026, 3, 2);   // lunes

            assertThat(RecurrenceCalculator.occurrenceAt(start, Frequency.WEEKLY, 1, 1))
                    .isEqualTo(LocalDate.of(2026, 3, 9));
            assertThat(RecurrenceCalculator.occurrenceAt(start, Frequency.WEEKLY, 1, 4))
                    .isEqualTo(LocalDate.of(2026, 3, 30));
        }

        @Test
        @DisplayName("trimestral salta 3 meses")
        void quarterly() {
            LocalDate start = LocalDate.of(2026, 1, 15);

            assertThat(RecurrenceCalculator.occurrenceAt(start, Frequency.QUARTERLY, 1, 1))
                    .isEqualTo(LocalDate.of(2026, 4, 15));
            assertThat(RecurrenceCalculator.occurrenceAt(start, Frequency.QUARTERLY, 1, 4))
                    .isEqualTo(LocalDate.of(2027, 1, 15));
        }

        @Test
        @DisplayName("semestral salta 6 meses")
        void semiannual() {
            assertThat(RecurrenceCalculator.occurrenceAt(
                    LocalDate.of(2026, 1, 15), Frequency.SEMIANNUAL, 1, 1))
                    .isEqualTo(LocalDate.of(2026, 7, 15));
        }

        @Test
        @DisplayName("anual salta 12 meses")
        void annual() {
            assertThat(RecurrenceCalculator.occurrenceAt(
                    LocalDate.of(2026, 3, 10), Frequency.ANNUAL, 1, 2))
                    .isEqualTo(LocalDate.of(2028, 3, 10));
        }

        @Test
        @DisplayName("intervalCount multiplica: MONTHLY x2 = cada dos meses")
        void intervalCountMultiplies() {
            LocalDate start = LocalDate.of(2026, 1, 15);

            assertThat(RecurrenceCalculator.occurrenceAt(start, Frequency.MONTHLY, 2, 1))
                    .isEqualTo(LocalDate.of(2026, 3, 15));
            assertThat(RecurrenceCalculator.occurrenceAt(start, Frequency.MONTHLY, 2, 3))
                    .isEqualTo(LocalDate.of(2026, 7, 15));
        }

        @Test
        @DisplayName("WEEKLY x2 = cada dos semanas")
        void biweekly() {
            assertThat(RecurrenceCalculator.occurrenceAt(
                    LocalDate.of(2026, 3, 2), Frequency.WEEKLY, 2, 1))
                    .isEqualTo(LocalDate.of(2026, 3, 16));
        }
    }

    @Nested
    @DisplayName("Siguiente ocurrencia y fin de regla")
    class NextAfter {

        @Test
        @DisplayName("devuelve la primera posterior a la fecha dada")
        void findsNextAfterDate() {
            LocalDate next = RecurrenceCalculator.nextAfter(
                    LocalDate.of(2026, 1, 15), Frequency.MONTHLY, 1, 0,
                    LocalDate.of(2026, 1, 15), null, null);

            assertThat(next).isEqualTo(LocalDate.of(2026, 2, 15));
        }

        @Test
        @DisplayName("salta hasta el presente si la regla es vieja")
        void skipsAheadForOldRules() {
            // Regla de hace dos años que se reactiva: debe converger, no
            // devolver una fecha del pasado.
            LocalDate next = RecurrenceCalculator.nextAfter(
                    LocalDate.of(2024, 1, 15), Frequency.MONTHLY, 1, 0,
                    LocalDate.of(2026, 3, 20), null, null);

            assertThat(next).isEqualTo(LocalDate.of(2026, 4, 15));
        }

        @Test
        @DisplayName("null cuando se pasa de endDate: la regla terminó")
        void returnsNullPastEndDate() {
            LocalDate next = RecurrenceCalculator.nextAfter(
                    LocalDate.of(2026, 1, 15), Frequency.MONTHLY, 1, 2,
                    LocalDate.of(2026, 3, 15),
                    LocalDate.of(2026, 3, 31), null);

            assertThat(next).isNull();
        }

        @Test
        @DisplayName("null cuando se alcanza maxOccurrences")
        void returnsNullAtMaxOccurrences() {
            // 3 ocurrencias (índices 0, 1, 2). Tras la 2 no hay más.
            LocalDate next = RecurrenceCalculator.nextAfter(
                    LocalDate.of(2026, 1, 15), Frequency.MONTHLY, 1, 2,
                    LocalDate.of(2026, 3, 15), null, 3);

            assertThat(next).isNull();
        }

        @Test
        @DisplayName("con maxOccurrences=3 se generan exactamente 3")
        void respectsMaxOccurrencesExactly() {
            LocalDate start = LocalDate.of(2026, 1, 15);
            int generated = 1;   // la de startDate ya cuenta
            LocalDate cursor = start;

            for (int i = 0; i < 10; i++) {
                LocalDate next = RecurrenceCalculator.nextAfter(
                        start, Frequency.MONTHLY, 1, generated - 1, cursor, null, 3);
                if (next == null) {
                    break;
                }
                cursor = next;
                generated++;
            }

            assertThat(generated).isEqualTo(3);
            assertThat(cursor).isEqualTo(LocalDate.of(2026, 3, 15));
        }
    }

    @Nested
    @DisplayName("Primera ocurrencia")
    class FirstOccurrence {

        @Test
        @DisplayName("es startDate, aunque esté en el pasado")
        void isStartDateEvenInThePast() {
            LocalDate past = LocalDate.of(2020, 1, 15);

            // Crear hoy una regla que empezó hace años significa "genera lo que
            // me falta", no "empieza mañana".
            assertThat(RecurrenceCalculator.firstOccurrence(past, null, null)).isEqualTo(past);
        }

        @Test
        @DisplayName("null si la regla nace ya terminada")
        void nullWhenBornExpired() {
            assertThat(RecurrenceCalculator.firstOccurrence(
                    LocalDate.of(2026, 5, 1), LocalDate.of(2026, 4, 1), null))
                    .isNull();

            assertThat(RecurrenceCalculator.firstOccurrence(
                    LocalDate.of(2026, 5, 1), null, 0))
                    .isNull();
        }
    }
}
