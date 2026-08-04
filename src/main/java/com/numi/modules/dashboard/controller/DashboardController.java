package com.numi.modules.dashboard.controller;

import com.numi.common.enums.TransactionType;
import com.numi.common.security.AuthenticatedUser;
import com.numi.modules.dashboard.dto.DashboardResponse;
import com.numi.modules.dashboard.service.DashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/dashboard")
@RequiredArgsConstructor
@Validated
@Tag(name = "Dashboard", description = "Indicadores y resumen financiero")
public class DashboardController {

    private final DashboardService dashboardService;

    @GetMapping
    @Operation(summary = "Resumen completo",
            description = """
                    **Una pantalla, una petición.** Devuelve todo lo que necesita la home:
                    balance, mes, semana, categorías, presupuesto, metas, próximos
                    vencimientos, actividad reciente y notificaciones sin leer.

                    Los endpoints granulares de abajo existen para refrescar un widget
                    suelto sin recargar el resto.

                    Todo se calcula en TU zona horaria: "hoy" es tu hoy, no el del servidor.
                    """)
    @ApiResponse(responseCode = "200", description = "Resumen financiero")
    ResponseEntity<DashboardResponse> overview(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return ResponseEntity.ok(dashboardService.overview(currentUser.id()));
    }

    @GetMapping("/balance")
    @Operation(summary = "Balance actual",
            description = """
                    `current` cuenta **solo hasta hoy**. Los movimientos que agendaste con
                    fecha futura existen y se consultan, pero no cuentan aquí: programar el
                    arriendo del mes que viene no puede descuadrar el dinero que tienes
                    esta tarde.

                    `scheduledFuture` es lo agendado, y `projected` la suma de ambos: cómo
                    quedaría tu balance si todo lo programado ocurre.
                    """)
    ResponseEntity<DashboardResponse.BalanceSummary> balance(
            @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return ResponseEntity.ok(dashboardService.balance(currentUser.id()));
    }

    @GetMapping("/monthly-summary")
    @Operation(summary = "Totales de un mes",
            description = "Con la comparación contra el mes anterior. Sin parámetros, el mes en curso.")
    ResponseEntity<DashboardResponse.PeriodSummary> monthlySummary(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month) {

        if (year == null || month == null) {
            java.time.YearMonth now = java.time.YearMonth.now();
            year = year != null ? year : now.getYear();
            month = month != null ? month : now.getMonthValue();
        }
        return ResponseEntity.ok(dashboardService.monthlySummary(currentUser.id(), year, month));
    }

    @GetMapping("/weekly-summary")
    @Operation(summary = "Resumen de la semana",
            description = """
                    La semana actual y su comparación con la anterior.

                    "Esta semana" respeta tu preferencia `weekStartDay`: con `SUNDAY`, el
                    rango es distinto que con `MONDAY`.
                    """)
    ResponseEntity<DashboardResponse.WeeklySummary> weeklySummary(
            @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return ResponseEntity.ok(dashboardService.weeklySummary(currentUser.id()));
    }

    @GetMapping("/spending-by-category")
    @Operation(summary = "Desglose por categoría",
            description = """
                    Ordenado de mayor a menor. Sin rango, el mes en curso.

                    `percentOfTotal` se calcula sobre el gasto total del período, no sobre
                    los que devuelve `limit`: si se calculara sobre el top 5, sumarían 100%
                    entre ellas y parecería que ahí se te va todo.
                    """)
    ResponseEntity<List<DashboardResponse.CategorySpendingItem>> spendingByCategory(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Parameter(description = "EXPENSE por defecto")
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @Parameter(description = "Corta a las N primeras. Sin valor, todas.")
            @RequestParam(required = false) @Min(1) @Max(50) Integer limit) {

        return ResponseEntity.ok(
                dashboardService.spendingByCategory(currentUser.id(), type, from, to, limit));
    }

    @GetMapping("/upcoming")
    @Operation(summary = "Próximos gastos recurrentes",
            description = "`daysUntil` negativo significa que ya venció y el job aún no lo ha generado (corre de madrugada).")
    ResponseEntity<List<DashboardResponse.UpcomingItem>> upcoming(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(defaultValue = "30") @Min(1) @Max(365) int days) {
        return ResponseEntity.ok(dashboardService.upcoming(currentUser.id(), days));
    }

    @GetMapping("/recent-activity")
    @Operation(summary = "Últimos movimientos")
    ResponseEntity<List<DashboardResponse.RecentTransaction>> recentActivity(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int limit) {
        return ResponseEntity.ok(dashboardService.recentActivity(currentUser.id(), limit));
    }
}
