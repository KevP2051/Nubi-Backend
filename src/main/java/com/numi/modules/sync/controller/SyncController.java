package com.numi.modules.sync.controller;

import com.numi.common.security.AuthenticatedUser;
import com.numi.modules.sync.dto.SyncChangesResponse;
import com.numi.modules.sync.service.SyncService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@RestController
@RequestMapping("/api/v1/sync")
@RequiredArgsConstructor
@Tag(name = "Sync", description = "Delta de cambios para la base de datos local de la app")
public class SyncController {

    private final SyncService syncService;

    @GetMapping("/changes")
    @Operation(summary = "Cambios desde una marca de agua",
            description = """
                    Devuelve lo que se ha creado, modificado o borrado desde `since`.

                    **Bucle del cliente:**
                    1. Llama sin `since` la primera vez (o después de borrar la base local).
                    2. Aplica `changes` y luego `deletions` — en ese orden: un borrado gana
                       sobre una edición.
                    3. Si `hasMore` es true, vuelve a llamar con `nextSince` tal cual.
                    4. Cuando `hasMore` es false, guarda `nextSince` menos un par de segundos
                       de margen y para. El porqué del margen está en el propio campo.

                    Si `fullResyncRequired` viene a true, tu marca de agua es más antigua que
                    la retención de borrados: borra la base local y empieza por el paso 1.

                    Este endpoint **no recibe cambios**. Para subir lo que registraste sin
                    conexión usa los endpoints normales de cada recurso: enviando el `id` que
                    ya le diste, reintentar no duplica nada.
                    """)
    @ApiResponse(responseCode = "200", description = "Delta de cambios")
    ResponseEntity<SyncChangesResponse> changes(
            @AuthenticationPrincipal AuthenticatedUser currentUser,

            @Parameter(description = "Marca de agua de la última sincronización. Omítela para bajarlo todo.",
                    example = "2026-07-28T12:00:00Z")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant since,

            @Parameter(description = "Máximo de filas por entidad. Se acota entre 1 y 2000.")
            @RequestParam(defaultValue = "500") int limit) {

        return ResponseEntity.ok(syncService.changes(currentUser.id(), since, limit));
    }
}
