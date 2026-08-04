package com.numi.modules.sync.dto;

import com.numi.modules.budget.dto.BudgetResponse;
import com.numi.modules.category.dto.CategoryResponse;
import com.numi.modules.notification.dto.NotificationResponse;
import com.numi.modules.planning.dto.MonthlyPlanResponse;
import com.numi.modules.recurring.dto.OccurrenceResponse;
import com.numi.modules.recurring.dto.RecurringTransactionResponse;
import com.numi.modules.savings.dto.ContributionResponse;
import com.numi.modules.savings.dto.SavingsGoalResponse;
import com.numi.modules.transaction.dto.TransactionResponse;
import com.numi.modules.user.dto.UserPreferencesResponse;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;

@Schema(description = "Lo que ha cambiado desde la marca de agua del cliente")
public record SyncChangesResponse(

        @Schema(description = "Hora del servidor al empezar a resolver la petición")
        Instant serverTime,

        @Schema(description = """
                Marca de agua para la siguiente llamada. Null solo si hace falta \
                resincronizar entero.

                Cuando `hasMore` es false, réstale un par de segundos antes de guardarla: \
                una fila escrita dentro de una transacción larga puede llevar un \
                `updated_at` anterior al commit y no haber sido visible todavía. Como los \
                upserts del cliente son idempotentes, repetir dos segundos no cuesta nada. \
                Mientras `hasMore` sea true, úsala tal cual o la paginación no avanzaría.""")
        Instant nextSince,

        @Schema(description = "Quedan cambios: vuelve a llamar con `nextSince` antes de darte por sincronizado")
        boolean hasMore,

        @Schema(description = """
                Tu marca de agua es más antigua que la retención de borrados: el servidor \
                ya no sabe qué desapareció. Borra la base local y vuelve a llamar sin \
                `since`.""")
        boolean fullResyncRequired,

        Changes changes,

        @Schema(description = "Aplícalas después de los cambios: un borrado gana sobre una edición")
        List<SyncDeletion> deletions
) {

    /**
     * Plantillas no están, y no es un olvido: la entrada desapareció del menú
     * porque se solapaban con las recurrencias. Replicar algo que no se ve sería
     * ancho de banda y esquema local a cambio de nada.
     */
    @Schema(description = "Altas y modificaciones, agrupadas por entidad")
    public record Changes(
            List<CategoryResponse> categories,
            List<TransactionResponse> transactions,

            @Schema(description = "Cada plan viaja entero, con sus líneas dentro")
            List<MonthlyPlanResponse> monthlyPlans,

            @Schema(description = "Cada presupuesto viaja entero, con sus límites por categoría")
            List<BudgetResponse> budgets,

            List<SavingsGoalResponse> savingsGoals,
            List<ContributionResponse> contributions,
            List<RecurringTransactionResponse> recurring,
            List<OccurrenceResponse> occurrences,
            List<NotificationResponse> notifications,

            @Schema(description = "Solo si cambiaron desde la marca de agua. Hay una fila por usuario.")
            UserPreferencesResponse preferences
    ) {
        public static final Changes EMPTY = new Changes(
                List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), null);
    }
}
