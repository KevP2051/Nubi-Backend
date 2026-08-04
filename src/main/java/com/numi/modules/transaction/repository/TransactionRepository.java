package com.numi.modules.transaction.repository;

import com.numi.common.enums.TransactionSource;
import com.numi.common.enums.TransactionType;
import com.numi.modules.transaction.entity.Transaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TransactionRepository extends JpaRepository<Transaction, UUID> {

    /** Con la categoría cargada: el detalle siempre la muestra. */
    @Query("SELECT t FROM Transaction t JOIN FETCH t.category WHERE t.id = :id AND t.user.id = :userId")
    Optional<Transaction> findByIdAndUserId(@Param("id") UUID id, @Param("userId") UUID userId);

    /**
     * Listado filtrable y paginado.
     * <p>
     * Cada filtro null actúa como "sin filtro". Resuelve todas las combinaciones
     * con una sola consulta en vez de con Criteria API: Postgres descarta las
     * ramas {@code :x IS NULL} en tiempo de planificación, así que el plan es el
     * mismo que si el filtro no estuviera escrito.
     * <p>
     * countQuery explícita porque la principal lleva JOIN FETCH: Spring Data no
     * sabe derivar el count de una consulta con fetch y fallaría al arrancar.
     * El count no necesita la categoría, así que además sale más barato.
     */
    @Query(value = """
            SELECT t FROM Transaction t
              JOIN FETCH t.category
             WHERE t.user.id = :userId
               AND (CAST(:from AS date) IS NULL OR t.transactionDate >= :from)
               AND (CAST(:to AS date) IS NULL OR t.transactionDate <= :to)
               AND (:type IS NULL OR t.type = :type)
               AND (:categoryId IS NULL OR t.category.id = :categoryId)
               AND (:minAmount IS NULL OR t.amount >= :minAmount)
               AND (:maxAmount IS NULL OR t.amount <= :maxAmount)
               AND (:source IS NULL OR t.source = :source)
               AND (CAST(:searchPattern AS string) IS NULL
                    OR lower(t.description) LIKE CAST(:searchPattern AS string) ESCAPE '!')
            """,
            countQuery = """
                    SELECT COUNT(t) FROM Transaction t
                     WHERE t.user.id = :userId
                       AND (CAST(:from AS date) IS NULL OR t.transactionDate >= :from)
                       AND (CAST(:to AS date) IS NULL OR t.transactionDate <= :to)
                       AND (:type IS NULL OR t.type = :type)
                       AND (:categoryId IS NULL OR t.category.id = :categoryId)
                       AND (:minAmount IS NULL OR t.amount >= :minAmount)
                       AND (:maxAmount IS NULL OR t.amount <= :maxAmount)
                       AND (:source IS NULL OR t.source = :source)
                       AND (CAST(:searchPattern AS string) IS NULL
                            OR lower(t.description) LIKE CAST(:searchPattern AS string))
                    """)
    Page<Transaction> search(@Param("userId") UUID userId,
                             @Param("from") LocalDate from,
                             @Param("to") LocalDate to,
                             @Param("type") TransactionType type,
                             @Param("categoryId") UUID categoryId,
                             @Param("minAmount") BigDecimal minAmount,
                             @Param("maxAmount") BigDecimal maxAmount,
                             @Param("source") TransactionSource source,
                             /*
                              * Patrón LIKE ya montado y en minúsculas ("%mercado%"), no el
                              * texto crudo. Dos razones, y la primera es un fallo real:
                              *
                              * 1. Con concat('%', :search, '%') y :search null, Postgres no
                              *    puede tipar el parámetro: el operador || existe para text
                              *    y para bytea, la expresión queda ambigua y resuelve a
                              *    bytea. Entonces lower(bytea) no existe y la consulta
                              *    revienta con un 500 — en la petición más común de la app,
                              *    y de forma no determinista según cómo negocie el tipo el
                              *    driver. El CAST explícito lo cierra.
                              *
                              * 2. Concatenar en SQL obliga a construir la cadena por fila.
                              *    Hacerlo una vez en Java es gratis.
                              *
                              * El ESCAPE '!' de la consulta tampoco es decorativo: un LIKE
                              * en HQL sin cláusula ESCAPE explícita genera "escape ''", o
                              * sea SIN carácter de escape, y cualquier % o _ que el usuario
                              * escriba actuaría de comodín. Los escapa TransactionServiceImpl
                              * con ese mismo '!'.
                              */
                             @Param("searchPattern") String searchPattern,
                             Pageable pageable);

    /**
     * Totales de un rango, sumados por Postgres.
     * <p>
     * COALESCE porque SUM sobre cero filas devuelve NULL, no 0: sin él, un rango
     * sin movimientos daría NullPointerException al operar con el resultado.
     */
    @Query("""
            SELECT new com.numi.modules.transaction.repository.TransactionTotals(
                       COALESCE(SUM(CASE WHEN t.type = com.numi.common.enums.TransactionType.INCOME  THEN t.amount ELSE 0 END), 0),
                       COALESCE(SUM(CASE WHEN t.type = com.numi.common.enums.TransactionType.EXPENSE THEN t.amount ELSE 0 END), 0),
                       COUNT(t))
              FROM Transaction t
             WHERE t.user.id = :userId
               AND (CAST(:from AS date) IS NULL OR t.transactionDate >= :from)
               AND (CAST(:to AS date) IS NULL OR t.transactionDate <= :to)
            """)
    TransactionTotals totals(@Param("userId") UUID userId,
                             @Param("from") LocalDate from,
                             @Param("to") LocalDate to);

    /** Cuántos movimientos usan una categoría. Lo necesitará la fase 4b para el borrado con reasignación. */
    long countByCategoryIdAndUserId(UUID categoryId, UUID userId);

    /**
     * Gasto por categoría en un rango, agrupado por Postgres.
     * <p>
     * Es la consulta que alimenta el seguimiento de presupuesto. Se hace así y
     * no trayendo los movimientos para sumarlos en Java porque un usuario con
     * 5.000 movimientos al año haría que el dashboard cargara medio historial en
     * memoria para calcular seis totales.
     * <p>
     * Solo devuelve categorías con movimientos: las que tienen límite pero cero
     * gasto no aparecen, y el servicio las completa con cero.
     */
    @Query("""
            SELECT new com.numi.modules.transaction.repository.CategorySpending(
                       t.category.id, SUM(t.amount), COUNT(t))
              FROM Transaction t
             WHERE t.user.id = :userId
               AND t.type = :type
               AND t.transactionDate >= :from
               AND t.transactionDate <= :to
             GROUP BY t.category.id
            """)
    List<CategorySpending> spendingByCategory(@Param("userId") UUID userId,
                                              @Param("type") TransactionType type,
                                              @Param("from") LocalDate from,
                                              @Param("to") LocalDate to);

    /**
     * Total de un tipo en un rango.
     * <p>
     * COALESCE porque SUM sobre cero filas devuelve NULL: sin él, un mes sin
     * movimientos daría NullPointerException al operar el resultado.
     */
    @Query("""
            SELECT COALESCE(SUM(t.amount), 0)
              FROM Transaction t
             WHERE t.user.id = :userId
               AND t.type = :type
               AND t.transactionDate >= :from
               AND t.transactionDate <= :to
            """)
    BigDecimal totalByType(@Param("userId") UUID userId,
                           @Param("type") TransactionType type,
                           @Param("from") LocalDate from,
                           @Param("to") LocalDate to);
}
