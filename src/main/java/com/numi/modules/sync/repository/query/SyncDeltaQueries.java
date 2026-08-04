package com.numi.modules.sync.repository.query;

import com.numi.modules.budget.entity.Budget;
import com.numi.modules.category.entity.Category;
import com.numi.modules.notification.entity.Notification;
import com.numi.modules.planning.entity.MonthlyPlan;
import com.numi.modules.recurring.entity.RecurringOccurrence;
import com.numi.modules.recurring.entity.RecurringTransaction;
import com.numi.modules.savings.entity.SavingsContribution;
import com.numi.modules.savings.entity.SavingsGoal;
import com.numi.modules.transaction.entity.Transaction;
import com.numi.modules.user.entity.UserPreferences;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Todas las consultas del delta, en un sitio.
 * <p>
 * Un componente con EntityManager en vez de ocho interfaces de Spring Data:
 * son ocho variantes de la misma consulta —"lo mío modificado después de X, en
 * orden estable"— y tenerlas juntas hace evidente que siguen la misma forma.
 * Es la misma excepción documentada que usan dashboard y report: un agregador
 * de lectura pura puede consultar las tablas de otros módulos directamente.
 * <b>Nunca escribe.</b>
 * <p>
 * El desempate por id hace el orden total: sin él, dos filas con el mismo
 * updated_at podrían llegar en distinto orden entre páginas y la paginación se
 * saltaría alguna.
 * <p>
 * Ninguna consulta hace JOIN FETCH de una colección. Combinar eso con un límite
 * hace que Hibernate se traiga TODAS las filas a memoria y pagine ahí. Los
 * hijos se cargan al mapear, que ocurre dentro de la misma transacción de
 * lectura.
 */
@Repository
@RequiredArgsConstructor
public class SyncDeltaQueries {

    private final EntityManager em;

    public List<Category> categories(UUID userId, Instant since, int limit) {
        // Incluye las archivadas: para el cliente, archivar es un cambio de
        // estado que replicar. Por eso las categorías no necesitan lápida.
        return page("""
                SELECT c FROM Category c
                 WHERE c.user.id = :userId AND c.updatedAt > :since
                 ORDER BY c.updatedAt, c.id
                """, Category.class, userId, since, limit);
    }

    public List<Transaction> transactions(UUID userId, Instant since, int limit) {
        // JOIN FETCH de la categoría (relación to-one, no multiplica filas):
        // la respuesta la incluye y sin él serían N+1 consultas.
        return page("""
                SELECT t FROM Transaction t
                  JOIN FETCH t.category
                 WHERE t.user.id = :userId AND t.updatedAt > :since
                 ORDER BY t.updatedAt, t.id
                """, Transaction.class, userId, since, limit);
    }

    /**
     * Los planes viajan enteros, con sus líneas dentro.
     * <p>
     * El EXISTS no sobra: editar una línea no siempre toca el updated_at del
     * plan, y sin esa condición el cliente no se enteraría nunca de la línea
     * nueva. Mismo motivo en {@link #budgets}.
     */
    public List<MonthlyPlan> plans(UUID userId, Instant since, int limit) {
        return page("""
                SELECT p FROM MonthlyPlan p
                 WHERE p.user.id = :userId
                   AND (p.updatedAt > :since
                        OR EXISTS (SELECT 1 FROM MonthlyPlanItem i
                                    WHERE i.plan = p AND i.updatedAt > :since))
                 ORDER BY p.updatedAt, p.id
                """, MonthlyPlan.class, userId, since, limit);
    }

    public List<Budget> budgets(UUID userId, Instant since, int limit) {
        return page("""
                SELECT b FROM Budget b
                 WHERE b.user.id = :userId
                   AND (b.updatedAt > :since
                        OR EXISTS (SELECT 1 FROM BudgetCategoryLimit l
                                    WHERE l.budget = b AND l.updatedAt > :since))
                 ORDER BY b.updatedAt, b.id
                """, Budget.class, userId, since, limit);
    }

    public List<SavingsGoal> savingsGoals(UUID userId, Instant since, int limit) {
        return page("""
                SELECT g FROM SavingsGoal g
                 WHERE g.user.id = :userId AND g.updatedAt > :since
                 ORDER BY g.updatedAt, g.id
                """, SavingsGoal.class, userId, since, limit);
    }

    /** Aparte de las metas: el cliente calcula el progreso sumándolas. */
    public List<SavingsContribution> contributions(UUID userId, Instant since, int limit) {
        return page("""
                SELECT c FROM SavingsContribution c
                 WHERE c.user.id = :userId AND c.updatedAt > :since
                 ORDER BY c.updatedAt, c.id
                """, SavingsContribution.class, userId, since, limit);
    }

    public List<RecurringTransaction> recurring(UUID userId, Instant since, int limit) {
        return page("""
                SELECT r FROM RecurringTransaction r
                  JOIN FETCH r.category
                 WHERE r.user.id = :userId AND r.updatedAt > :since
                 ORDER BY r.updatedAt, r.id
                """, RecurringTransaction.class, userId, since, limit);
    }

    /** Sin user_id propio: cuelgan de la regla, y por ahí se filtra. */
    public List<RecurringOccurrence> occurrences(UUID userId, Instant since, int limit) {
        return page("""
                SELECT o FROM RecurringOccurrence o
                 WHERE o.recurringTransaction.user.id = :userId AND o.updatedAt > :since
                 ORDER BY o.updatedAt, o.id
                """, RecurringOccurrence.class, userId, since, limit);
    }

    public List<Notification> notifications(UUID userId, Instant since, int limit) {
        return page("""
                SELECT n FROM Notification n
                 WHERE n.user.id = :userId AND n.updatedAt > :since
                 ORDER BY n.updatedAt, n.id
                """, Notification.class, userId, since, limit);
    }

    /**
     * Hay una sola fila por usuario, así que no pagina ni puede truncar: o
     * cambió desde la marca de agua o no.
     */
    public Optional<UserPreferences> preferences(UUID userId, Instant since) {
        return page("""
                SELECT p FROM UserPreferences p
                 WHERE p.user.id = :userId AND p.updatedAt > :since
                """, UserPreferences.class, userId, since, 1)
                .stream().findFirst();
    }

    private <T> List<T> page(String jpql, Class<T> type, UUID userId, Instant since, int limit) {
        return em.createQuery(jpql, type)
                .setParameter("userId", userId)
                .setParameter("since", since)
                .setMaxResults(limit)
                .getResultList();
    }
}
