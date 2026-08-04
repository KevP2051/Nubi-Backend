package com.numi.modules.budget.controller;

import com.numi.common.security.AuthenticatedUser;
import com.numi.common.util.PeriodUtils;
import com.numi.modules.budget.dto.BudgetCategoryLimitResponse;
import com.numi.modules.budget.dto.BudgetResponse;
import com.numi.modules.budget.dto.BudgetTrackingResponse;
import com.numi.modules.budget.dto.CategoryLimitRequest;
import com.numi.modules.budget.dto.CreateBudgetRequest;
import com.numi.modules.budget.dto.UpdateBudgetRequest;
import com.numi.modules.budget.mapper.BudgetMapper;
import com.numi.modules.budget.service.BudgetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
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
@RequestMapping("/api/v1/budgets")
@RequiredArgsConstructor
@Tag(name = "Budgets", description = "Límites de gasto mensuales y su seguimiento")
public class BudgetController {

    private final BudgetService budgetService;
    private final BudgetMapper budgetMapper;

    @GetMapping
    @Operation(summary = "Listar presupuestos", description = "Sin los límites: para el detalle, usa el endpoint del período.")
    ResponseEntity<List<BudgetResponse>> list(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                              @Parameter(description = "Filtra por año")
                                              @RequestParam(required = false) Integer year) {
        return ResponseEntity.ok(budgetService.list(currentUser.id(), year).stream()
                .map(budgetMapper::toSummaryResponse)
                .toList());
    }

    @GetMapping("/{year}/{month}")
    @Operation(summary = "Consultar el presupuesto de un mes")
    @ApiResponse(responseCode = "404", description = "No hay presupuesto para ese mes", content = @Content)
    ResponseEntity<BudgetResponse> getByPeriod(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                               @PathVariable int year,
                                               @PathVariable int month) {
        return ResponseEntity.ok(budgetMapper.toResponse(
                budgetService.getByPeriod(currentUser.id(), PeriodUtils.parse(year, month))));
    }

    @GetMapping("/{year}/{month}/tracking")
    @Operation(summary = "Seguimiento del presupuesto",
            description = """
                    Cuánto llevas gastado contra cada límite, **calculado en vivo** sobre
                    tus movimientos. No hay contadores almacenados: el número siempre
                    refleja la realidad, aunque edites o borres un movimiento viejo.

                    Estados: `OK` (por debajo del umbral), `WARNING` (entre el umbral y
                    el límite) y `EXCEEDED` (te pasaste). Exceder **no bloquea** nada: el
                    gasto ya ocurrió y no dejarte anotarlo haría que la app mintiera
                    sobre tu balance.

                    `unbudgetedSpending` es lo gastado en categorías sin límite. No
                    cuenta para ningún estado, pero sí para el tope general — sin ese
                    dato, tener todos los límites en OK no significaría que vas bien.
                    """)
    @ApiResponse(responseCode = "404", description = "No hay presupuesto para ese mes", content = @Content)
    ResponseEntity<BudgetTrackingResponse> tracking(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                                    @PathVariable int year,
                                                    @PathVariable int month) {
        return ResponseEntity.ok(budgetService.tracking(currentUser.id(), PeriodUtils.parse(year, month)));
    }

    @PostMapping
    @Operation(summary = "Crear un presupuesto", description = "Uno por mes. El tope general es opcional.")
    @ApiResponse(responseCode = "201", description = "Creado")
    @ApiResponse(responseCode = "409", description = "Ya existe uno para ese mes", content = @Content)
    ResponseEntity<BudgetResponse> create(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                          @Valid @RequestBody CreateBudgetRequest request) {
        BudgetResponse created = budgetMapper.toResponse(budgetService.create(currentUser.id(), request));
        return ResponseEntity
                .created(URI.create("/api/v1/budgets/%d/%d".formatted(created.year(), created.month())))
                .body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Actualizar un presupuesto", description = "`totalLimit: null` quita el tope general.")
    ResponseEntity<BudgetResponse> update(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                          @PathVariable UUID id,
                                          @Valid @RequestBody UpdateBudgetRequest request) {
        return ResponseEntity.ok(budgetMapper.toResponse(budgetService.update(currentUser.id(), id, request)));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Eliminar un presupuesto",
            description = "Solo borra los límites. Los movimientos del mes no se tocan.")
    @ApiResponse(responseCode = "204", description = "Eliminado")
    ResponseEntity<Void> delete(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                @PathVariable UUID id) {
        budgetService.delete(currentUser.id(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/from-plan/{year}/{month}")
    @Operation(summary = "Sincronizar el presupuesto con la planificación del mes",
            description = """
                    Convierte el pronóstico en límites: el gasto esperado del plan pasa a
                    ser el tope general, y cada línea de gasto se convierte en un límite
                    de categoría con umbral de aviso al 80%.

                    Las líneas de **ingreso** se ignoran: "espero cobrar 3.2M de salario"
                    no es algo que se pueda limitar.

                    **Idempotente**: crea el presupuesto si no existe y lo pone al día si
                    ya está. El plan es la fuente única de los montos, así que cada
                    llamada los reescribe, añade las categorías nuevas y quita las que
                    salieron del plan. El umbral de aviso de cada categoría se conserva:
                    el monto lo decide el plan, pero cuándo avisar lo decides tú.

                    El diseño situaba esto en `POST /monthly-plans/{id}/generate-budget`.
                    Vive aquí porque el grafo de dependencias va `budget → planning`:
                    ponerlo en planning obligaría a ese módulo a conocer budget e
                    invertiría la dirección.
                    """)
    @ApiResponse(responseCode = "200", description = "Presupuesto sincronizado")
    @ApiResponse(responseCode = "404", description = "No hay planificación para ese mes", content = @Content)
    ResponseEntity<BudgetResponse> syncFromPlan(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                                @PathVariable int year,
                                                @PathVariable int month) {
        return ResponseEntity.ok(budgetMapper.toResponse(
                budgetService.syncFromPlan(currentUser.id(), PeriodUtils.parse(year, month))));
    }

    @PostMapping("/{id}/copy-from/{year}/{month}")
    @Operation(summary = "Copiar los límites de otro mes",
            description = """
                    Clona los límites del mes indicado. Las categorías archivadas desde
                    entonces se omiten.

                    Falla si el presupuesto destino ya tiene límites: no hay forma de
                    saber si querías fusionar o reemplazar, y equivocarse borraría lo que
                    pusiste a mano.
                    """)
    @ApiResponse(responseCode = "422", description = "El destino ya tiene límites", content = @Content)
    ResponseEntity<BudgetResponse> copyFrom(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                            @PathVariable UUID id,
                                            @PathVariable int year,
                                            @PathVariable int month) {
        return ResponseEntity.ok(budgetMapper.toResponse(
                budgetService.copyFrom(currentUser.id(), id, PeriodUtils.parse(year, month))));
    }

    @PostMapping("/{id}/categories")
    @Operation(summary = "Poner límite a una categoría",
            description = "Solo categorías de **gasto**: limitar cuánto ingresas no significa nada.")
    @ApiResponse(responseCode = "201", description = "Límite creado")
    @ApiResponse(responseCode = "422", description = "La categoría es de ingreso o está archivada", content = @Content)
    @ApiResponse(responseCode = "409", description = "Esa categoría ya tiene límite aquí", content = @Content)
    ResponseEntity<BudgetCategoryLimitResponse> addLimit(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                                         @PathVariable UUID id,
                                                         @Valid @RequestBody CategoryLimitRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                budgetMapper.toLimitResponse(budgetService.addLimit(currentUser.id(), id, request)));
    }

    @PutMapping("/{id}/categories/{limitId}")
    @Operation(summary = "Actualizar un límite")
    ResponseEntity<BudgetCategoryLimitResponse> updateLimit(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                                            @PathVariable UUID id,
                                                            @PathVariable UUID limitId,
                                                            @Valid @RequestBody CategoryLimitRequest request) {
        return ResponseEntity.ok(budgetMapper.toLimitResponse(
                budgetService.updateLimit(currentUser.id(), id, limitId, request)));
    }

    @DeleteMapping("/{id}/categories/{limitId}")
    @Operation(summary = "Quitar un límite")
    @ApiResponse(responseCode = "204", description = "Eliminado")
    ResponseEntity<Void> removeLimit(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                     @PathVariable UUID id,
                                     @PathVariable UUID limitId) {
        budgetService.removeLimit(currentUser.id(), id, limitId);
        return ResponseEntity.noContent().build();
    }
}
