package com.numi.modules.recurring.service;

import com.numi.common.enums.Frequency;
import com.numi.modules.recurring.dto.CreateRecurringRequest;
import com.numi.modules.recurring.dto.UpdateRecurringRequest;
import com.numi.modules.recurring.entity.OccurrenceStatus;
import com.numi.modules.recurring.entity.RecurringOccurrence;
import com.numi.modules.recurring.entity.RecurringTransaction;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface RecurringService {

    List<RecurringTransaction> list(UUID userId, Boolean active, Frequency frequency);

    RecurringTransaction get(UUID userId, UUID recurringId);

    RecurringTransaction create(UUID userId, CreateRecurringRequest request);

    RecurringTransaction update(UUID userId, UUID recurringId, UpdateRecurringRequest request);

    void delete(UUID userId, UUID recurringId);

    RecurringTransaction setActive(UUID userId, UUID recurringId, boolean active);

    List<RecurringTransaction> upcoming(UUID userId, int days);

    List<RecurringOccurrence> occurrences(UUID userId, UUID recurringId, OccurrenceStatus status);

    List<RecurringOccurrence> pendingOccurrences(UUID userId);

    /** Materializa una ocurrencia PENDING: crea la transacción. */
    RecurringOccurrence confirm(UUID userId, UUID occurrenceId);

    /** Descarta una ocurrencia. Su fecha queda ocupada: no se regenerará. */
    RecurringOccurrence skip(UUID userId, UUID occurrenceId);

    /**
     * Genera las ocurrencias vencidas de una regla.
     * <p>
     * <b>Idempotente</b>: llamarla dos veces no duplica nada, lo garantiza la
     * restricción única (recurring_transaction_id, scheduled_date).
     * <p>
     * Recibe el <b>id</b> y no la entidad a propósito. El job carga las reglas
     * fuera de transacción, así que llegarían detached: los cambios de estado
     * (nextOccurrenceDate, occurrencesCreated, active) no se persistirían y el
     * scheduler reintentaría la misma regla desde cero cada día para siempre —
     * funcionando solo de milagro, porque la restricción única iría descartando
     * los duplicados en silencio. Cargándola aquí dentro, queda gestionada.
     *
     * @return cuántas se generaron
     */
    int generateDue(UUID recurringId, LocalDate today);
}
