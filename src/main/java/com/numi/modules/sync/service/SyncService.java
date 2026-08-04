package com.numi.modules.sync.service;

import com.numi.modules.sync.dto.SyncChangesResponse;

import java.time.Instant;
import java.util.UUID;

/**
 * Interfaz pública del módulo sync: lo que necesita un cliente con base de
 * datos local para ponerse al día.
 * <p>
 * Solo lectura. El envío de cambios del cliente al servidor no pasa por aquí:
 * reutiliza los endpoints REST de cada módulo, que con los ids generados por el
 * cliente ya son idempotentes.
 */
public interface SyncService {

    /**
     * @param since null en la primera sincronización o tras un borrado de la base local
     * @param limit tope de filas por entidad; el servicio lo acota a un rango sensato
     */
    SyncChangesResponse changes(UUID userId, Instant since, int limit);
}
