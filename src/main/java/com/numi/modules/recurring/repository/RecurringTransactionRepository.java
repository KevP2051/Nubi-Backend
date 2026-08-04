package com.numi.modules.recurring.repository;

import com.numi.common.enums.Frequency;
import com.numi.modules.recurring.entity.RecurringTransaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecurringTransactionRepository extends JpaRepository<RecurringTransaction, UUID> {

    @Query("SELECT r FROM RecurringTransaction r JOIN FETCH r.category WHERE r.id = :id AND r.user.id = :userId")
    Optional<RecurringTransaction> findByIdAndUserId(@Param("id") UUID id, @Param("userId") UUID userId);

    @Query("""
            SELECT r FROM RecurringTransaction r
              JOIN FETCH r.category
             WHERE r.user.id = :userId
               AND (:active IS NULL OR r.active = :active)
               AND (:frequency IS NULL OR r.frequency = :frequency)
             ORDER BY r.nextOccurrenceDate ASC NULLS LAST, r.description
            """)
    List<RecurringTransaction> search(@Param("userId") UUID userId,
                                      @Param("active") Boolean active,
                                      @Param("frequency") Frequency frequency);

    /**
     * Las reglas que el scheduler debe procesar hoy.
     * <p>
     * Se apoya en el índice parcial idx_recurring_next_due, que solo contiene
     * reglas activas con fecha pendiente: el barrido diario no depende de
     * cuántas reglas históricas haya acumuladas.
     * <p>
     * De TODOS los usuarios, no de uno: es un job del sistema. El aislamiento
     * por usuario es de la API, no del scheduler.
     */
    @Query("""
            SELECT r FROM RecurringTransaction r
              JOIN FETCH r.category
              JOIN FETCH r.user
             WHERE r.active = TRUE
               AND r.nextOccurrenceDate IS NOT NULL
               AND r.nextOccurrenceDate <= :today
             ORDER BY r.nextOccurrenceDate
            """)
    List<RecurringTransaction> findDue(@Param("today") LocalDate today);

    /**
     * Próximos vencimientos de un usuario. Lo consume el dashboard.
     */
    @Query("""
            SELECT r FROM RecurringTransaction r
              JOIN FETCH r.category
             WHERE r.user.id = :userId
               AND r.active = TRUE
               AND r.nextOccurrenceDate IS NOT NULL
               AND r.nextOccurrenceDate <= :until
             ORDER BY r.nextOccurrenceDate
            """)
    List<RecurringTransaction> findUpcoming(@Param("userId") UUID userId, @Param("until") LocalDate until);

    /**
     * Reglas de gasto vivas que todavía pueden vencer dentro del período. Las
     * consume el presupuesto para calcular el dinero comprometido.
     * <p>
     * El filtro por fecha es solo un descarte grueso —cuántas veces cae cada
     * regla dentro de la ventana lo decide
     * {@link RecurringTransaction#occurrencesBetween}—, pero evita traerse las
     * reglas cuyo próximo vencimiento ya está fuera del mes.
     */
    @Query("""
            SELECT r FROM RecurringTransaction r
              JOIN FETCH r.category
             WHERE r.user.id = :userId
               AND r.active = TRUE
               AND r.type = com.numi.common.enums.TransactionType.EXPENSE
               AND r.nextOccurrenceDate IS NOT NULL
               AND r.nextOccurrenceDate <= :to
            """)
    List<RecurringTransaction> findActiveExpensesDueBy(@Param("userId") UUID userId,
                                                       @Param("to") LocalDate to);

    /**
     * Próximos vencimientos de TODOS los usuarios. Solo la usa el job de avisos:
     * es trabajo del sistema, no de un usuario concreto.
     */
    @Query("""
            SELECT r FROM RecurringTransaction r
              JOIN FETCH r.category
              JOIN FETCH r.user
             WHERE r.active = TRUE
               AND r.nextOccurrenceDate IS NOT NULL
               AND r.nextOccurrenceDate <= :until
             ORDER BY r.nextOccurrenceDate
            """)
    List<RecurringTransaction> findAllUpcoming(@Param("until") LocalDate until);
}
