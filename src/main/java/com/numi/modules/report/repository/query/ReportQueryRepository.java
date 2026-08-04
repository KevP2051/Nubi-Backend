package com.numi.modules.report.repository.query;

import com.numi.modules.transaction.entity.Transaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface ReportQueryRepository extends JpaRepository<Transaction, UUID> {

        /**
         * Serie temporal de ingresos y gastos, agrupada por día, semana o mes.
         * <p>
         * <b>SQL nativo</b>, y aquí no es opcional: {@code date_trunc} no existe en
         * JPQL, y la alternativa —traerse los movimientos y agruparlos en Java— haría
         * que un informe de dos años cargara medio historial en memoria para producir
         * 24 filas.
         * <p>
         * El {@code granularity} se interpola en el SQL, así que <b>tiene que venir
         * de un enum</b>, nunca de una cadena del cliente: sería inyección directa.
         * Lo garantiza {@code Granularity.sqlUnit()}.
         */
        @Query(value = """
                        SELECT date_trunc(:granularity, t.transaction_date)::date AS bucket,
                               COALESCE(SUM(CASE WHEN t.type = 'INCOME'  THEN t.amount ELSE 0 END), 0) AS income,
                               COALESCE(SUM(CASE WHEN t.type = 'EXPENSE' THEN t.amount ELSE 0 END), 0) AS expense,
                               COUNT(*) AS tx_count
                          FROM transactions t
                         WHERE t.user_id = :userId
                           AND t.transaction_date >= :from
                           AND t.transaction_date <= :to
                         GROUP BY bucket
                         ORDER BY bucket
                        """, nativeQuery = true)
        List<Object[]> timeSeriesRaw(@Param("userId") UUID userId,
                        @Param("granularity") String granularity,
                        @Param("from") LocalDate from,
                        @Param("to") LocalDate to);

        /**
         * Balance ANTERIOR al rango, para que la evolución no empiece en cero.
         * <p>
         * Sin esto, un informe de los últimos 3 meses mostraría el balance partiendo
         * de 0 e ignorando todo lo que el usuario ya tenía: la curva sería correcta
         * en forma pero falsa en altura.
         */
        @Query("""
                        SELECT COALESCE(SUM(
                                   CASE WHEN t.type = com.numi.common.enums.TransactionType.INCOME
                                        THEN t.amount ELSE -t.amount END), 0)
                          FROM Transaction t
                         WHERE t.user.id = :userId
                           AND t.transactionDate < :before
                        """)
        java.math.BigDecimal balanceBefore(@Param("userId") UUID userId, @Param("before") LocalDate before);

        /** Fecha del primer movimiento. Sirve para no generar series de años vacíos. */
        @Query("SELECT MIN(t.transactionDate) FROM Transaction t WHERE t.user.id = :userId")
        LocalDate firstTransactionDate(@Param("userId") UUID userId);
}
