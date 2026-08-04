package com.numi.modules.report.controller;

import com.numi.common.enums.TransactionType;
import com.numi.common.security.AuthenticatedUser;
import com.numi.modules.planning.dto.PlanExecutionResponse;
import com.numi.modules.planning.service.MonthlyPlanService;
import com.numi.modules.report.dto.Granularity;
import com.numi.modules.report.dto.ReportDtos;
import com.numi.modules.report.service.ReportService;
import com.numi.common.util.PeriodUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/reports")
@RequiredArgsConstructor
@Validated
@Tag(name = "Reports", description = "Estadísticas e información histórica")
public class ReportController {

    private final ReportService reportService;
    private final MonthlyPlanService planService;

    @GetMapping("/expenses-by-category")
    @Operation(summary = "Gastos por categoría",
            description = "Con el porcentaje sobre el total y el importe medio por movimiento: distingue 'muchos gastos pequeños' de 'uno grande'.")
    @ApiResponse(responseCode = "422", description = "Rango inválido o demasiado amplio", content = @Content)
    ResponseEntity<ReportDtos.CategoryBreakdown> expensesByCategory(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {

        return ResponseEntity.ok(reportService.categoryBreakdown(
                currentUser.id(), TransactionType.EXPENSE, from, to));
    }

    @GetMapping("/income-by-category")
    @Operation(summary = "Ingresos por categoría")
    ResponseEntity<ReportDtos.CategoryBreakdown> incomeByCategory(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {

        return ResponseEntity.ok(reportService.categoryBreakdown(
                currentUser.id(), TransactionType.INCOME, from, to));
    }

    @GetMapping("/balance-evolution")
    @Operation(summary = "Evolución del balance",
            description = """
                    Serie temporal agrupada por día, semana o mes.

                    `openingBalance` es lo que tenías **antes** del rango: la curva parte de
                    ahí y no de cero. Sin ese dato, un informe de los últimos 3 meses
                    tendría la forma correcta pero la altura falsa.
                    """)
    @ApiResponse(responseCode = "422", description = "Rango inválido o superior a 5 años", content = @Content)
    ResponseEntity<ReportDtos.BalanceEvolution> balanceEvolution(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @Parameter(description = "DAY, WEEK o MONTH")
            @RequestParam(defaultValue = "MONTH") Granularity granularity) {

        return ResponseEntity.ok(reportService.balanceEvolution(currentUser.id(), from, to, granularity));
    }

    @GetMapping("/monthly-comparison")
    @Operation(summary = "Comparación entre meses",
            description = """
                    Los últimos N meses del año indicado, con las medias del período.

                    `savingsRate` es qué porcentaje de lo que ingresas te queda. Negativo
                    significa que gastas más de lo que entra. Null si no hubo ingresos.
                    """)
    ResponseEntity<ReportDtos.MonthlyComparison> monthlyComparison(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam int year,
            @Parameter(description = "Cuántos meses hacia atrás desde diciembre de ese año")
            @RequestParam(defaultValue = "12") @Min(1) @Max(24) Integer months) {

        return ResponseEntity.ok(reportService.monthlyComparison(currentUser.id(), year, months));
    }

    @GetMapping("/trends")
    @Operation(summary = "Tendencia de ingresos o gastos",
            description = """
                    `direction` compara la media de la primera mitad del período con la de
                    la segunda: `RISING`, `FALLING` o `STABLE`.

                    Es deliberadamente simple, no una regresión. Comparar solo el primer
                    punto con el último dejaría que un mes atípico decidiera la tendencia
                    de un año entero. Por debajo del 5% de variación se considera `STABLE`:
                    lo demás sería anunciar ruido como tendencia.
                    """)
    ResponseEntity<ReportDtos.Trend> trends(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Parameter(description = "EXPENSE por defecto")
            @RequestParam(defaultValue = "EXPENSE") TransactionType type,
            @RequestParam(defaultValue = "12") @Min(2) @Max(24) int months) {

        return ResponseEntity.ok(reportService.trend(currentUser.id(), type, months));
    }

    @GetMapping("/plan-vs-actual/{year}/{month}")
    @Operation(summary = "Planificación contra ejecución real",
            description = """
                    Alias de `GET /monthly-plans/{year}/{month}/execution`, expuesto aquí
                    porque el diseño lo lista entre los reports.

                    Delega en el módulo de planning: la lógica no se duplica.
                    """)
    @ApiResponse(responseCode = "404", description = "No hay planificación para ese mes", content = @Content)
    ResponseEntity<PlanExecutionResponse> planVsActual(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable int year,
            @PathVariable int month) {

        return ResponseEntity.ok(planService.execution(currentUser.id(), PeriodUtils.parse(year, month)));
    }
}
