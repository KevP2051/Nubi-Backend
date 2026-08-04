package com.numi.modules.planning.controller;

import com.numi.common.security.AuthenticatedUser;
import com.numi.common.util.PeriodUtils;
import com.numi.modules.planning.dto.CreateMonthlyPlanRequest;
import com.numi.modules.planning.dto.MonthlyPlanItemResponse;
import com.numi.modules.planning.dto.MonthlyPlanResponse;
import com.numi.modules.planning.dto.PlanExecutionResponse;
import com.numi.modules.planning.dto.PlanItemRequest;
import com.numi.modules.planning.dto.UpdateMonthlyPlanRequest;
import com.numi.modules.planning.mapper.MonthlyPlanMapper;
import com.numi.modules.planning.service.MonthlyPlanService;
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
@RequestMapping("/api/v1/monthly-plans")
@RequiredArgsConstructor
@Tag(name = "Monthly Planning", description = "Pronóstico mensual: cuánto esperas ingresar, gastar y ahorrar")
public class MonthlyPlanController {

    private final MonthlyPlanService planService;
    private final MonthlyPlanMapper planMapper;

    @GetMapping
    @Operation(summary = "Listar planificaciones",
            description = "Sin los ítems: para el detalle, usa el endpoint del período.")
    ResponseEntity<List<MonthlyPlanResponse>> list(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Parameter(description = "Filtra por año. Sin valor, devuelve todas.")
            @RequestParam(required = false) Integer year) {

        return ResponseEntity.ok(planService.list(currentUser.id(), year).stream()
                .map(planMapper::toSummaryResponse)
                .toList());
    }

    @GetMapping("/{year}/{month}")
    @Operation(summary = "Consultar la planificación de un mes",
            description = "Con sus ítems y las advertencias de coherencia.")
    @ApiResponse(responseCode = "404", description = "No hay planificación para ese mes", content = @Content)
    ResponseEntity<MonthlyPlanResponse> getByPeriod(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                                    @PathVariable int year,
                                                    @PathVariable int month) {
        return ResponseEntity.ok(planMapper.toResponse(
                planService.getByPeriod(currentUser.id(), PeriodUtils.parse(year, month))));
    }

    @GetMapping("/{year}/{month}/execution")
    @Operation(summary = "Plan contra realidad",
            description = """
                    Compara lo planificado con lo que realmente pasó: ingresos, gastos,
                    ahorro y —si el plan tiene ítems— cada categoría.

                    El "ahorro real" es lo que sobró (ingresos − gastos), no lo que se
                    apartó a metas: con un único balance, el dinero no gastado *es* el
                    ahorro del mes.

                    `achievementPercent` viene null cuando lo esperado era cero: dividir
                    por cero no da "infinito por ciento", da que la pregunta no aplica.
                    """)
    @ApiResponse(responseCode = "404", description = "No hay planificación para ese mes", content = @Content)
    ResponseEntity<PlanExecutionResponse> execution(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                                    @PathVariable int year,
                                                    @PathVariable int month) {
        return ResponseEntity.ok(planService.execution(currentUser.id(), PeriodUtils.parse(year, month)));
    }

    @PostMapping
    @Operation(summary = "Crear una planificación",
            description = "Una por mes. Las advertencias de coherencia no impiden guardar: es un pronóstico, no contabilidad.")
    @ApiResponse(responseCode = "201", description = "Creada")
    @ApiResponse(responseCode = "409", description = "Ya existe una para ese mes", content = @Content)
    ResponseEntity<MonthlyPlanResponse> create(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                               @Valid @RequestBody CreateMonthlyPlanRequest request) {
        MonthlyPlanResponse created = planMapper.toResponse(planService.create(currentUser.id(), request));
        return ResponseEntity
                .created(URI.create("/api/v1/monthly-plans/%d/%d".formatted(created.year(), created.month())))
                .body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Actualizar una planificación",
            description = """
                    El período no se puede cambiar: mover un plan de julio a agosto
                    chocaría con el de agosto.

                    Un plan se edita siempre; no hay estados. `updatedAt` en la respuesta
                    dice cuándo se tocó por última vez.

                    Los totales son un piso: si llegan por debajo de lo que ya suman las
                    líneas del plan, se suben hasta esa suma en vez de rechazar la
                    petición.
                    """)
    ResponseEntity<MonthlyPlanResponse> update(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                               @PathVariable UUID id,
                                               @Valid @RequestBody UpdateMonthlyPlanRequest request) {
        return ResponseEntity.ok(planMapper.toResponse(planService.update(currentUser.id(), id, request)));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Eliminar una planificación")
    @ApiResponse(responseCode = "204", description = "Eliminada")
    ResponseEntity<Void> delete(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                @PathVariable UUID id) {
        planService.delete(currentUser.id(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/items")
    @Operation(summary = "Añadir una línea al plan",
            description = "El tipo lo determina la categoría. Una categoría solo puede aparecer una vez por plan.")
    @ApiResponse(responseCode = "201", description = "Añadida")
    @ApiResponse(responseCode = "409", description = "Esa categoría ya está en el plan", content = @Content)
    ResponseEntity<MonthlyPlanItemResponse> addItem(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                                    @PathVariable UUID id,
                                                    @Valid @RequestBody PlanItemRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                planMapper.toItemResponse(planService.addItem(currentUser.id(), id, request)));
    }

    @PutMapping("/{id}/items/{itemId}")
    @Operation(summary = "Actualizar una línea del plan")
    ResponseEntity<MonthlyPlanItemResponse> updateItem(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                                       @PathVariable UUID id,
                                                       @PathVariable UUID itemId,
                                                       @Valid @RequestBody PlanItemRequest request) {
        return ResponseEntity.ok(planMapper.toItemResponse(
                planService.updateItem(currentUser.id(), id, itemId, request)));
    }

    @DeleteMapping("/{id}/items/{itemId}")
    @Operation(summary = "Quitar una línea del plan")
    @ApiResponse(responseCode = "204", description = "Eliminada")
    ResponseEntity<Void> removeItem(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                    @PathVariable UUID id,
                                    @PathVariable UUID itemId) {
        planService.removeItem(currentUser.id(), id, itemId);
        return ResponseEntity.noContent().build();
    }
}
