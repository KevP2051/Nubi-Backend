package com.numi.modules.savings.controller;

import com.numi.common.security.AuthenticatedUser;
import com.numi.modules.savings.dto.ContributionResponse;
import com.numi.modules.savings.dto.CreateContributionRequest;
import com.numi.modules.savings.dto.CreateSavingsGoalRequest;
import com.numi.modules.savings.dto.SavingsGoalResponse;
import com.numi.modules.savings.dto.UpdateSavingsGoalRequest;
import com.numi.modules.savings.entity.GoalStatus;
import com.numi.modules.savings.entity.SavingsGoal;
import com.numi.modules.savings.mapper.SavingsMapper;
import com.numi.modules.savings.service.SavingsService;
import com.numi.modules.user.service.UserService;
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

import java.math.BigDecimal;
import java.net.URI;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/savings-goals")
@RequiredArgsConstructor
@Tag(name = "Savings Goals", description = "Metas de ahorro y sus aportes")
public class SavingsController {

        private final SavingsService savingsService;
        private final SavingsMapper savingsMapper;
        private final UserService userService;

        @GetMapping
        @Operation(summary = "Listar metas", description = "Con su progreso calculado. Los saldos salen de UNA consulta agregada, no de una por meta.")
        ResponseEntity<List<SavingsGoalResponse>> list(@AuthenticationPrincipal AuthenticatedUser currentUser,
                        @Parameter(description = "Filtra por estado") @RequestParam(required = false) GoalStatus status) {

                List<SavingsGoal> goals = savingsService.list(currentUser.id(), status);
                Map<UUID, BigDecimal> balances = savingsService.balances(currentUser.id());
                ZoneId zone = userZone(currentUser);

                return ResponseEntity.ok(goals.stream()
                                .map(g -> savingsMapper.toResponse(g, balances.getOrDefault(g.getId(), BigDecimal.ZERO),
                                                zone))
                                .toList());
        }

        @GetMapping("/{id}")
        @Operation(summary = "Consultar una meta")
        @ApiResponse(responseCode = "404", description = "No existe, o es de otro usuario", content = @Content)
        ResponseEntity<SavingsGoalResponse> get(@AuthenticationPrincipal AuthenticatedUser currentUser,
                        @PathVariable UUID id) {
                return ResponseEntity.ok(response(currentUser, savingsService.get(currentUser.id(), id)));
        }

        @GetMapping("/{id}/progress")
        @Operation(summary = "Progreso de una meta", description = "Alias de GET /{id}: el progreso ya viene en la meta. Existe porque el diseño lo listaba aparte.")
        ResponseEntity<SavingsGoalResponse> progress(@AuthenticationPrincipal AuthenticatedUser currentUser,
                        @PathVariable UUID id) {
                return ResponseEntity.ok(response(currentUser, savingsService.get(currentUser.id(), id)));
        }

        @PostMapping
        @Operation(summary = "Crear una meta")
        @ApiResponse(responseCode = "201", description = "Creada")
        @ApiResponse(responseCode = "409", description = "Ya tienes una meta con ese nombre", content = @Content)
        ResponseEntity<SavingsGoalResponse> create(@AuthenticationPrincipal AuthenticatedUser currentUser,
                        @Valid @RequestBody CreateSavingsGoalRequest request) {
                SavingsGoalResponse created = response(currentUser, savingsService.create(currentUser.id(), request));
                return ResponseEntity.created(URI.create("/api/v1/savings-goals/" + created.id())).body(created);
        }

        @PutMapping("/{id}")
        @Operation(summary = "Actualizar una meta", description = """
                        `status` admite ACTIVE o CANCELLED. **COMPLETED no se puede fijar a
                        mano**: se alcanza aportando hasta el objetivo. Dejar declararse
                        completado permitiría una meta "lograda" con cero ahorrado.

                        Cambiar el objetivo recalcula el estado: bajarlo puede completar la
                        meta, subirlo puede reabrirla.
                        """)
        @ApiResponse(responseCode = "422", description = "Se intentó fijar COMPLETED a mano", content = @Content)
        ResponseEntity<SavingsGoalResponse> update(@AuthenticationPrincipal AuthenticatedUser currentUser,
                        @PathVariable UUID id,
                        @Valid @RequestBody UpdateSavingsGoalRequest request) {
                return ResponseEntity.ok(response(currentUser, savingsService.update(currentUser.id(), id, request)));
        }

        @DeleteMapping("/{id}")
        @Operation(summary = "Eliminar una meta", description = "Los movimientos que generaron sus aportes se conservan: ese dinero salió de verdad.")
        @ApiResponse(responseCode = "204", description = "Eliminada")
        ResponseEntity<Void> delete(@AuthenticationPrincipal AuthenticatedUser currentUser,
                        @PathVariable UUID id) {
                savingsService.delete(currentUser.id(), id);
                return ResponseEntity.noContent().build();
        }

        @GetMapping("/{id}/contributions")
        @Operation(summary = "Historial de aportes y retiros")
        ResponseEntity<List<ContributionResponse>> contributions(@AuthenticationPrincipal AuthenticatedUser currentUser,
                        @PathVariable UUID id) {
                return ResponseEntity.ok(savingsService.contributions(currentUser.id(), id).stream()
                                .map(savingsMapper::toResponse)
                                .toList());
        }

        @PostMapping("/{id}/contributions")
        @Operation(summary = "Aportar o retirar", description = """
                        Con `createTransaction: true` (por defecto) el movimiento es **real**:

                        * `DEPOSIT` → gasto en tu categoría de Ahorro. El balance baja: ese
                          dinero ya no está disponible.
                        * `WITHDRAWAL` → ingreso en "Retiro de ahorro". El balance sube: el
                          dinero vuelve a estar disponible para gastarlo.

                        Las dos categorías son la pareja que hace el ciclo reversible. Sin la
                        segunda, retirar para gastar descontaría dos veces: una al apartar y
                        otra al comprar.

                        Con `createTransaction: false` solo se registra el apartado contable y
                        el balance no cambia. Sirve para cargar ahorro que ya tenías antes de
                        usar Numi, sin inventar movimientos.

                        No se puede retirar más de lo acumulado.
                        """)
        @ApiResponse(responseCode = "201", description = "Registrado")
        @ApiResponse(responseCode = "422", description = "Retiro superior a lo acumulado, o meta cancelada", content = @Content)
        ResponseEntity<ContributionResponse> addContribution(@AuthenticationPrincipal AuthenticatedUser currentUser,
                        @PathVariable UUID id,
                        @Valid @RequestBody CreateContributionRequest request) {
                return ResponseEntity.status(HttpStatus.CREATED).body(
                                savingsMapper.toResponse(
                                                savingsService.addContribution(currentUser.id(), id, request)));
        }

        @DeleteMapping("/{id}/contributions/{contributionId}")
        @Operation(summary = "Eliminar un aporte", description = "Si movió dinero real, el movimiento también se borra: existía solo para representar ese apartado.")
        @ApiResponse(responseCode = "204", description = "Eliminado")
        ResponseEntity<Void> deleteContribution(@AuthenticationPrincipal AuthenticatedUser currentUser,
                        @PathVariable UUID id,
                        @PathVariable UUID contributionId) {
                savingsService.deleteContribution(currentUser.id(), id, contributionId);
                return ResponseEntity.noContent().build();
        }

        // ============================================================

        private SavingsGoalResponse response(AuthenticatedUser currentUser, SavingsGoal goal) {
                return savingsMapper.toResponse(
                                goal,
                                savingsService.balanceOf(currentUser.id(), goal.getId()),
                                userZone(currentUser));
        }

        private ZoneId userZone(AuthenticatedUser currentUser) {
                return userService.getPreferences(currentUser.id()).zoneId();
        }
}
