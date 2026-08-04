package com.numi.modules.recurring.controller;

import com.numi.common.enums.Frequency;
import com.numi.common.security.AuthenticatedUser;
import com.numi.modules.recurring.dto.CreateRecurringRequest;
import com.numi.modules.recurring.dto.OccurrenceResponse;
import com.numi.modules.recurring.dto.RecurringTransactionResponse;
import com.numi.modules.recurring.dto.UpdateRecurringRequest;
import com.numi.modules.recurring.dto.UpdateStatusRequest;
import com.numi.modules.recurring.entity.OccurrenceStatus;
import com.numi.modules.recurring.mapper.RecurringMapper;
import com.numi.modules.recurring.service.RecurringService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/recurring-transactions")
@RequiredArgsConstructor
@Validated
@Tag(name = "Recurring Transactions", description = "Movimientos que se repiten solos")
public class RecurringController {

    private final RecurringService recurringService;
    private final RecurringMapper recurringMapper;

    @GetMapping
    @Operation(summary = "Listar reglas recurrentes")
    ResponseEntity<List<RecurringTransactionResponse>> list(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Parameter(description = "Filtra por activas o pausadas")
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) Frequency frequency) {

        return ResponseEntity.ok(recurringService.list(currentUser.id(), active, frequency).stream()
                .map(recurringMapper::toResponse)
                .toList());
    }

    @GetMapping("/upcoming")
    @Operation(summary = "Próximos vencimientos",
            description = "Reglas activas cuya siguiente ocurrencia cae dentro de los próximos N días.")
    ResponseEntity<List<RecurringTransactionResponse>> upcoming(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Parameter(description = "Ventana en días")
            @RequestParam(defaultValue = "30") @Min(1) @Max(365) int days) {

        return ResponseEntity.ok(recurringService.upcoming(currentUser.id(), days).stream()
                .map(recurringMapper::toResponse)
                .toList());
    }

    @GetMapping("/occurrences/pending")
    @Operation(summary = "Ocurrencias esperando confirmación",
            description = "Lo que el scheduler generó y aún no has confirmado ni descartado.")
    ResponseEntity<List<OccurrenceResponse>> pending(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return ResponseEntity.ok(recurringService.pendingOccurrences(currentUser.id()).stream()
                .map(recurringMapper::toResponse)
                .toList());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consultar una regla")
    @ApiResponse(responseCode = "404", description = "No existe, o es de otro usuario", content = @Content)
    ResponseEntity<RecurringTransactionResponse> get(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                                     @PathVariable UUID id) {
        return ResponseEntity.ok(recurringMapper.toResponse(recurringService.get(currentUser.id(), id)));
    }

    @PostMapping
    @Operation(summary = "Crear una regla",
            description = """
                    El tipo lo determina la categoría.

                    `startDate` puede estar en el pasado: entonces se generará lo pendiente
                    (hasta 24 ocurrencias por ejecución, para que reactivar una regla vieja
                    no desplome el balance de golpe).

                    `autoPost: false` (por defecto) deja cada ocurrencia PENDING para que la
                    confirmes. Un movimiento que aparece solo en tu balance sin que lo
                    autorices es dinero que la app se inventa; actívalo para lo que de
                    verdad es fijo.
                    """)
    @ApiResponse(responseCode = "201", description = "Creada")
    ResponseEntity<RecurringTransactionResponse> create(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                                        @Valid @RequestBody CreateRecurringRequest request) {
        RecurringTransactionResponse created =
                recurringMapper.toResponse(recurringService.create(currentUser.id(), request));
        return ResponseEntity.created(URI.create("/api/v1/recurring-transactions/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Actualizar una regla",
            description = """
                    `startDate` no se puede cambiar: desplazaría el calendario entero y las
                    ocurrencias ya generadas quedarían en fechas que la regla ya no
                    reconoce. Para eso, pausa esta y crea otra.
                    """)
    ResponseEntity<RecurringTransactionResponse> update(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                                        @PathVariable UUID id,
                                                        @Valid @RequestBody UpdateRecurringRequest request) {
        return ResponseEntity.ok(recurringMapper.toResponse(
                recurringService.update(currentUser.id(), id, request)));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Pausar o reanudar",
            description = "Al reanudar, la próxima fecha se recalcula desde HOY: una regla pausada seis meses no te suelta seis recibos de golpe.")
    ResponseEntity<RecurringTransactionResponse> setStatus(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                                           @PathVariable UUID id,
                                                           @Valid @RequestBody UpdateStatusRequest request) {
        return ResponseEntity.ok(recurringMapper.toResponse(
                recurringService.setActive(currentUser.id(), id, request.active())));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Eliminar una regla",
            description = "**Los movimientos ya generados se conservan**: fueron gastos reales. Borras la regla para dejar de pagar, no para fingir que nunca pagaste.")
    @ApiResponse(responseCode = "204", description = "Eliminada")
    ResponseEntity<Void> delete(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                @PathVariable UUID id) {
        recurringService.delete(currentUser.id(), id);
        return ResponseEntity.noContent().build();
    }

    // ============================================================
    //  Ocurrencias
    // ============================================================

    @GetMapping("/{id}/occurrences")
    @Operation(summary = "Historial de ocurrencias de una regla")
    ResponseEntity<List<OccurrenceResponse>> occurrences(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                                         @PathVariable UUID id,
                                                         @RequestParam(required = false) OccurrenceStatus status) {
        return ResponseEntity.ok(recurringService.occurrences(currentUser.id(), id, status).stream()
                .map(recurringMapper::toResponse)
                .toList());
    }

    @PostMapping("/occurrences/{occurrenceId}/confirm")
    @Operation(summary = "Confirmar una ocurrencia", description = "Crea el movimiento real.")
    @ApiResponse(responseCode = "422", description = "La ocurrencia ya estaba confirmada o descartada", content = @Content)
    ResponseEntity<OccurrenceResponse> confirm(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                               @PathVariable UUID occurrenceId) {
        return ResponseEntity.ok(recurringMapper.toResponse(
                recurringService.confirm(currentUser.id(), occurrenceId)));
    }

    @PostMapping("/occurrences/{occurrenceId}/skip")
    @Operation(summary = "Descartar una ocurrencia",
            description = "No se crea nada. Su fecha queda ocupada, así que el scheduler no la regenerará mañana.")
    ResponseEntity<OccurrenceResponse> skip(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                            @PathVariable UUID occurrenceId) {
        return ResponseEntity.ok(recurringMapper.toResponse(
                recurringService.skip(currentUser.id(), occurrenceId)));
    }
}
