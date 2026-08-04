package com.numi.modules.dashboard.repository.query;

import com.numi.modules.transaction.entity.Transaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface DashboardQueryRepository extends JpaRepository<Transaction, UUID> {

    /**
     * El balance actual: todo lo que ha entrado menos todo lo que ha salido,
     * <b>hasta hoy inclusive</b>.
     * <p>
     * El filtro por fecha es la regla §5.4 del diseño hecha SQL: se permiten
     * movimientos futuros para agendar, pero no cuentan para el dinero que hay
     * hoy. Sin este WHERE, programar el arriendo del mes que viene descuadraría
     * el balance de esta tarde.
     * <p>
     * {@code today} lo calcula quien llama con la ZONA DEL USUARIO, no con la del
     * servidor: a las 20:00 del 31 en Bogotá ya es día 1 en UTC.
     */
    @Query("""
            SELECT COALESCE(SUM(
                       CASE WHEN t.type = com.numi.common.enums.TransactionType.INCOME
                            THEN t.amount ELSE -t.amount END), 0)
              FROM Transaction t
             WHERE t.user.id = :userId
               AND t.transactionDate <= :today
            """)
    BigDecimal currentBalance(@Param("userId") UUID userId, @Param("today") LocalDate today);

    /**
     * Totales de un rango, en una sola pasada.
     * <p>
     * Devuelve ingresos y gastos juntos: pedirlos por separado duplicaría el
     * escaneo del mismo índice.
     */
    @Query("""
            SELECT new com.numi.modules.dashboard.repository.query.PeriodTotals(
                       COALESCE(SUM(CASE WHEN t.type = com.numi.common.enums.TransactionType.INCOME  THEN t.amount ELSE 0 END), 0),
                       COALESCE(SUM(CASE WHEN t.type = com.numi.common.enums.TransactionType.EXPENSE THEN t.amount ELSE 0 END), 0),
                       COUNT(t))
              FROM Transaction t
             WHERE t.user.id = :userId
               AND t.transactionDate >= :from
               AND t.transactionDate <= :to
            """)
    PeriodTotals totalsBetween(@Param("userId") UUID userId,
                               @Param("from") LocalDate from,
                               @Param("to") LocalDate to);

    /**
     * Gasto por categoría en un rango, ya ordenado de mayor a menor.
     * <p>
     * El ORDER BY va en SQL y no en Java: "las categorías donde más gasto" se
     * corta a las 5 primeras, y ordenar en memoria obligaría a traerlas todas.
     */
    @Query("""
            SELECT new com.numi.modules.dashboard.repository.query.CategoryTotal(
                       c.id, c.name, c.icon, c.color, SUM(t.amount), COUNT(t))
              FROM Transaction t
              JOIN t.category c
             WHERE t.user.id = :userId
               AND t.type = :type
               AND t.transactionDate >= :from
               AND t.transactionDate <= :to
             GROUP BY c.id, c.name, c.icon, c.color
             ORDER BY SUM(t.amount) DESC
            """)
    List<CategoryTotal> totalsByCategory(@Param("userId") UUID userId,
                                         @Param("type") com.numi.common.enums.TransactionType type,
                                         @Param("from") LocalDate from,
                                         @Param("to") LocalDate to);

    /** Los últimos movimientos registrados, para el resumen de actividad. */
    @Query("""
            SELECT t FROM Transaction t
              JOIN FETCH t.category
             WHERE t.user.id = :userId
             ORDER BY t.transactionDate DESC, t.createdAt DESC
            """)
    List<Transaction> recentActivity(@Param("userId") UUID userId,
                                     org.springframework.data.domain.Pageable pageable);
}
