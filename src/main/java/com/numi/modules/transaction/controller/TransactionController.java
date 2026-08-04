package com.numi.modules.transaction.controller;

import com.numi.common.dto.PageResponse;
import com.numi.common.enums.TransactionSource;
import com.numi.common.enums.TransactionType;
import com.numi.common.exception.BusinessRuleException;
import com.numi.common.security.AuthenticatedUser;
import com.numi.modules.transaction.dto.CreateTransactionRequest;
import com.numi.modules.transaction.dto.TransactionResponse;
import com.numi.modules.transaction.dto.TransactionSummaryResponse;
import com.numi.modules.transaction.dto.UpdateTransactionRequest;
import com.numi.modules.transaction.mapper.TransactionMapper;
import com.numi.modules.transaction.repository.TransactionTotals;
import com.numi.modules.transaction.service.TransactionFilter;
import com.numi.modules.transaction.service.TransactionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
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

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/transactions")
@RequiredArgsConstructor
@Tag(name = "Transactions", description = "Movimientos: ingresos y gastos")
public class TransactionController {

        private static final Set<String> SORTABLE_FIELDS = Set.of("transactionDate", "amount", "createdAt",
                        "description");

        private final TransactionService transactionService;
        private final TransactionMapper transactionMapper;

        @GetMapping
        @Operation(summary = "Listar movimientos", description = """
                        Paginado y filtrable. Todos los filtros son opcionales y se combinan
                        con AND. Por defecto, los más recientes primero.

                        Ordenable por: `transactionDate`, `amount`, `createdAt`, `description`.
                        Ejemplo: `?sort=amount,desc`.
                        """)
        @ApiResponse(responseCode = "200", description = "Página de movimientos")
        @ApiResponse(responseCode = "422", description = "Rango de fechas o importes invertido", content = @Content)
        ResponseEntity<PageResponse<TransactionResponse>> search(
                        @AuthenticationPrincipal AuthenticatedUser currentUser,

                        @Parameter(description = "Desde (inclusive)", example = "2026-07-01") @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,

                        @Parameter(description = "Hasta (inclusive)", example = "2026-07-31") @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,

                        @Parameter(description = "INCOME o EXPENSE") @RequestParam(required = false) TransactionType type,

                        @RequestParam(required = false) UUID categoryId,

                        @Parameter(description = "Importe mínimo (inclusive)") @RequestParam(required = false) BigDecimal minAmount,

                        @Parameter(description = "Importe máximo (inclusive)") @RequestParam(required = false) BigDecimal maxAmount,

                        @Parameter(description = "Origen del movimiento") @RequestParam(required = false) TransactionSource source,

                        @Parameter(description = "Texto libre en la descripción, insensible a mayúsculas") @RequestParam(required = false) String search,

                        @PageableDefault(size = 20, sort = "transactionDate", direction = Sort.Direction.DESC) Pageable pageable) {

                TransactionFilter filter = new TransactionFilter(
                                from, to, type, categoryId, minAmount, maxAmount, source, search);

                return ResponseEntity.ok(PageResponse.from(
                                transactionService.search(currentUser.id(), filter, requireSortable(pageable)),
                                transactionMapper::toResponse));
        }

        @GetMapping("/summary")
        @Operation(summary = "Totales de un rango", description = """
                        Ingresos, gastos y neto del rango. Los suma la base de datos.

                        Es literal: si el rango incluye fechas futuras, esos movimientos
                        cuentan. El *balance actual* (fase 7) es otra cosa — solo cuenta
                        hasta hoy, para que agendar el arriendo del mes que viene no
                        descuadre el dinero de hoy.
                        """)
        ResponseEntity<TransactionSummaryResponse> summary(
                        @AuthenticationPrincipal AuthenticatedUser currentUser,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {

                TransactionTotals totals = transactionService.totals(currentUser.id(), from, to);

                return ResponseEntity.ok(new TransactionSummaryResponse(
                                from, to,
                                totals.totalIncome(),
                                totals.totalExpense(),
                                totals.net(),
                                totals.count()));
        }

        @GetMapping("/{id}")
        @Operation(summary = "Consultar un movimiento")
        @ApiResponse(responseCode = "404", description = "No existe, o es de otro usuario", content = @Content)
        ResponseEntity<TransactionResponse> get(@AuthenticationPrincipal AuthenticatedUser currentUser,
                        @PathVariable UUID id) {
                return ResponseEntity.ok(transactionMapper.toResponse(
                                transactionService.get(currentUser.id(), id)));
        }

        @PostMapping
        @Operation(summary = "Registrar un movimiento", description = """
                        El **tipo lo determina la categoría**: no se envía. Elegir "Mercado"
                        ya significa que es un gasto.

                        La divisa sale de tus preferencias y queda congelada en el movimiento.

                        Se admiten fechas futuras (para agendar), pero no cuentan para el
                        balance actual.

                        **Idempotente si envías `id`.** Es lo que usa la app para subir lo
                        que registraste sin conexión: reenviar el mismo id devuelve el
                        movimiento que ya está guardado en vez de duplicarlo.
                        """)
        @ApiResponse(responseCode = "201", description = "Registrado, o ya existía con ese id")
        @ApiResponse(responseCode = "404", description = "La categoría no existe o es de otro usuario", content = @Content)
        @ApiResponse(responseCode = "409", description = "El `id` enviado ya está en uso", content = @Content)
        @ApiResponse(responseCode = "422", description = "La categoría está archivada", content = @Content)
        ResponseEntity<TransactionResponse> create(@AuthenticationPrincipal AuthenticatedUser currentUser,
                        @Valid @RequestBody CreateTransactionRequest request) {
                TransactionResponse created = transactionMapper.toResponse(
                                transactionService.create(currentUser.id(), request));

                return ResponseEntity.created(URI.create("/api/v1/transactions/" + created.id())).body(created);
        }

        @PutMapping("/{id}")
        @Operation(summary = "Editar un movimiento", description = """
                        Cambiar la categoría cambia el tipo: mover un movimiento de "Mercado"
                        a "Salario" lo convierte en ingreso.

                        La divisa y el origen no se pueden modificar: son hechos históricos.

                        Se puede editar un movimiento cuya categoría fue archivada después,
                        pero no moverlo hacia una categoría archivada.
                        """)
        ResponseEntity<TransactionResponse> update(@AuthenticationPrincipal AuthenticatedUser currentUser,
                        @PathVariable UUID id,
                        @Valid @RequestBody UpdateTransactionRequest request) {
                return ResponseEntity.ok(transactionMapper.toResponse(
                                transactionService.update(currentUser.id(), id, request)));
        }

        @DeleteMapping("/{id}")
        @Operation(summary = "Eliminar un movimiento", description = "Borrado real, no lógico: un movimiento que no ocurrió no debe dejar rastro en el balance.")
        @ApiResponse(responseCode = "204", description = "Eliminado")
        ResponseEntity<Void> delete(@AuthenticationPrincipal AuthenticatedUser currentUser,
                        @PathVariable UUID id) {
                transactionService.delete(currentUser.id(), id);
                return ResponseEntity.noContent().build();
        }

        private Pageable requireSortable(Pageable pageable) {
                for (Sort.Order order : pageable.getSort()) {
                        if (!SORTABLE_FIELDS.contains(order.getProperty())) {
                                throw new BusinessRuleException(
                                                "No se puede ordenar por '%s'. Campos válidos: %s"
                                                                .formatted(order.getProperty(),
                                                                                String.join(", ", SORTABLE_FIELDS)));
                        }
                }
                return pageable;
        }
}
