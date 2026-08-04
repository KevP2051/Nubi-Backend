package com.numi.modules.savings.service;

import com.numi.common.enums.TransactionSource;
import com.numi.common.exception.BusinessRuleException;
import com.numi.common.exception.ConflictException;
import com.numi.common.exception.ResourceNotFoundException;
import com.numi.common.sync.SyncEntityType;
import com.numi.common.sync.TombstoneService;
import com.numi.common.util.MoneyFormat;
import com.numi.modules.category.entity.Category;
import com.numi.modules.category.service.CategoryService;
import com.numi.modules.savings.dto.CreateContributionRequest;
import com.numi.modules.savings.dto.CreateSavingsGoalRequest;
import com.numi.modules.savings.dto.UpdateSavingsGoalRequest;
import com.numi.modules.savings.entity.ContributionType;
import com.numi.modules.savings.entity.GoalStatus;
import com.numi.modules.savings.entity.SavingsContribution;
import com.numi.modules.savings.entity.SavingsGoal;
import com.numi.modules.savings.repository.SavingsContributionRepository;
import com.numi.modules.savings.repository.SavingsGoalRepository;
import com.numi.modules.transaction.dto.CreateTransactionRequest;
import com.numi.modules.transaction.entity.Transaction;
import com.numi.modules.transaction.service.TransactionService;
import com.numi.modules.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class SavingsServiceImpl implements SavingsService {

    /** Categoría de gasto que descuenta del balance al apartar dinero. */
    private static final String SAVINGS_KEY = "SAVINGS";

    /** Categoría de ingreso que lo devuelve al retirarlo. Ver V14. */
    private static final String SAVINGS_WITHDRAWAL_KEY = "SAVINGS_WITHDRAWAL";

    private final SavingsGoalRepository goalRepository;
    private final SavingsContributionRepository contributionRepository;
    private final CategoryService categoryService;
    private final TransactionService transactionService;
    private final UserService userService;
    private final TombstoneService tombstoneService;

    // ============================================================
    //  CRUD de metas
    // ============================================================

    @Override
    public List<SavingsGoal> list(UUID userId, GoalStatus status) {
        return goalRepository.search(userId, status);
    }

    @Override
    public SavingsGoal get(UUID userId, UUID goalId) {
        return goalRepository.findByIdAndUserId(goalId, userId)
                .orElseThrow(() -> ResourceNotFoundException.of("Meta de ahorro", goalId));
    }

    @Override
    @Transactional
    public SavingsGoal create(UUID userId, CreateSavingsGoalRequest request) {
        String name = request.name().trim();
        requireNameAvailable(userId, name, null);

        SavingsGoal goal = SavingsGoal.builder()
                .user(userService.getById(userId))
                .name(name)
                .description(trimToNull(request.description()))
                .targetAmount(request.targetAmount())
                .targetDate(request.targetDate())
                .icon(request.icon() != null ? request.icon().trim() : "piggy-bank")
                .color(request.color() != null ? request.color().toUpperCase(Locale.ROOT) : "#009688")
                .status(GoalStatus.ACTIVE)
                .build();

        return goalRepository.save(goal);
    }

    @Override
    @Transactional
    public SavingsGoal update(UUID userId, UUID goalId, UpdateSavingsGoalRequest request) {
        SavingsGoal goal = get(userId, goalId);
        String name = request.name().trim();

        requireNameAvailable(userId, name, goalId);

        if (request.status() == GoalStatus.COMPLETED) {
            // COMPLETED lo marca el sistema al alcanzar el objetivo, no el
            // cliente: dejar declararse completado permitiría una meta "lograda"
            // con cero ahorrado, y el progreso dejaría de significar nada.
            throw new BusinessRuleException(
                    "El estado COMPLETED se alcanza aportando hasta el objetivo, no se puede fijar a mano. "
                            + "Usa ACTIVE o CANCELLED.");
        }

        goal.setName(name);
        goal.setDescription(trimToNull(request.description()));
        goal.setTargetAmount(request.targetAmount());
        goal.setTargetDate(request.targetDate());
        if (request.icon() != null) {
            goal.setIcon(request.icon().trim());
        }
        if (request.color() != null) {
            goal.setColor(request.color().toUpperCase(Locale.ROOT));
        }

        if (goal.getStatus() == GoalStatus.COMPLETED && request.status() == GoalStatus.ACTIVE) {
            goal.reopen();
        } else {
            goal.setStatus(request.status());
        }

        // Bajar el objetivo puede haber completado la meta; subirlo, reabierto.
        refreshCompletion(goal);
        return goal;
    }

    @Override
    @Transactional
    public void delete(UUID userId, UUID goalId) {
        SavingsGoal goal = get(userId, goalId);

        // Las contribuciones caen por CASCADE, pero las TRANSACCIONES no: su FK
        // apunta a users. Es lo correcto — borrar la meta del viaje no puede
        // hacer que el dinero que apartaste reaparezca en tu balance como si
        // nunca hubiera salido.
        goalRepository.delete(goal);

        // Las contribuciones caen por CASCADE y no llevan lápida propia: el
        // cliente replica la misma relación padre-hijo.
        tombstoneService.record(userId, SyncEntityType.SAVINGS_GOAL, goalId);

        log.info("Meta {} eliminada; las transacciones asociadas se conservan", goalId);
    }

    // ============================================================
    //  Progreso
    // ============================================================

    @Override
    public BigDecimal balanceOf(UUID userId, UUID goalId) {
        get(userId, goalId);   // 404 si no es suya
        return goalRepository.balanceOf(goalId);
    }

    @Override
    public Map<UUID, BigDecimal> balances(UUID userId) {
        return goalRepository.balancesByGoal(userId);
    }

    // ============================================================
    //  Contribuciones
    // ============================================================

    @Override
    public List<SavingsContribution> contributions(UUID userId, UUID goalId) {
        get(userId, goalId);
        return contributionRepository.findByGoal(goalId, userId);
    }

    @Override
    @Transactional
    public SavingsContribution addContribution(UUID userId, UUID goalId, CreateContributionRequest request) {
        SavingsGoal goal = get(userId, goalId);

        if (goal.getStatus() == GoalStatus.CANCELLED) {
            throw new BusinessRuleException(
                    "La meta '%s' está cancelada. Reactívala para seguir aportando.".formatted(goal.getName()));
        }

        BigDecimal current = goalRepository.balanceOf(goalId);

        if (request.type() == ContributionType.WITHDRAWAL && request.amount().compareTo(current) > 0) {
            // No se puede retirar lo que no se apartó: dejaría la meta con saldo
            // negativo, que no significa nada.
            throw new BusinessRuleException(
                    "No puedes retirar %s: la meta solo tiene %s acumulados."
                            .formatted(MoneyFormat.cop(request.amount()), MoneyFormat.cop(current)));
        }

        SavingsContribution contribution = SavingsContribution.builder()
                .goal(goal)
                .user(userService.getById(userId))
                .type(request.type())
                .amount(request.amount())
                .contributionDate(request.contributionDate())
                .notes(trimToNull(request.notes()))
                .build();

        if (request.createTransaction()) {
            contribution.setTransaction(materializeMovement(userId, goal, request));
        }

        goal.addContribution(contribution);
        goalRepository.flush();

        refreshCompletion(goal);
        return contribution;
    }

    @Override
    @Transactional
    public void deleteContribution(UUID userId, UUID goalId, UUID contributionId) {
        SavingsGoal goal = get(userId, goalId);

        SavingsContribution contribution = contributionRepository.findByIdAndUserId(contributionId, userId)
                .orElseThrow(() -> ResourceNotFoundException.of("Contribución", contributionId));

        if (!contribution.getGoal().getId().equals(goalId)) {
            throw ResourceNotFoundException.of("Contribución", contributionId);
        }

        Transaction linked = contribution.getTransaction();

        goal.getContributions().remove(contribution);
        contributionRepository.delete(contribution);
        contributionRepository.flush();

        // Aquí sí hace falta lápida propia: la meta sigue viva, así que el
        // cliente no tiene ningún borrado de padre del que deducir esta baja.
        // El movimiento asociado deja la suya al pasar por transactionService.
        tombstoneService.record(userId, SyncEntityType.SAVINGS_CONTRIBUTION, contributionId);

        // Si el aporte movió dinero real, borrarlo debe devolverlo al balance:
        // el movimiento existía solo para representar ese apartado. Dejarlo
        // huérfano sería un gasto en "Ahorro" que ya no ahorra nada.
        if (linked != null) {
            transactionService.delete(userId, linked.getId());
        }

        refreshCompletion(goal);
    }

    // ============================================================

    /**
     * Crea el movimiento real que respalda el aporte o el retiro (decisión #3).
     * <p>
     * La pareja de categorías es lo que hace el ciclo reversible:
     * <ul>
     *   <li>DEPOSIT → gasto en "Ahorro": el dinero deja de estar disponible.</li>
     *   <li>WITHDRAWAL → ingreso en "Retiro de ahorro": vuelve a estarlo.</li>
     * </ul>
     * Sin el segundo, retirar para gastar descontaría dos veces: una al apartar
     * y otra al comprar.
     */
    private Transaction materializeMovement(UUID userId, SavingsGoal goal, CreateContributionRequest request) {
        boolean deposit = request.type() == ContributionType.DEPOSIT;

        // Por systemKey y no por nombre: el usuario pudo renombrar "Ahorro" a
        // "Guardadito" (son suyas, decisión #1). El systemKey sobrevive.
        Category category = categoryService.getBySystemKey(
                userId, deposit ? SAVINGS_KEY : SAVINGS_WITHDRAWAL_KEY);

        String description = deposit
                ? "Aporte a: " + goal.getName()
                : "Retiro de: " + goal.getName();

        return transactionService.create(
                userId,
                new CreateTransactionRequest(
                        category.getId(),
                        request.amount(),
                        request.contributionDate(),
                        description,
                        request.notes()),
                TransactionSource.MANUAL,
                goal.getId());   // sourceReferenceId: de qué meta salió
    }

    /**
     * Ajusta el estado según el saldo. Se llama tras cualquier cambio que pueda
     * cruzar el objetivo en cualquiera de los dos sentidos.
     */
    private void refreshCompletion(SavingsGoal goal) {
        if (goal.getStatus() == GoalStatus.CANCELLED) {
            return;
        }

        BigDecimal current = goalRepository.balanceOf(goal.getId());
        boolean reached = current.compareTo(goal.getTargetAmount()) >= 0;

        if (reached && goal.getStatus() != GoalStatus.COMPLETED) {
            goal.markCompleted();
            log.info("Meta {} alcanzada: {} de {}", goal.getId(),
                    current.toPlainString(), goal.getTargetAmount().toPlainString());

        } else if (!reached && goal.getStatus() == GoalStatus.COMPLETED) {
            // Se retiró dinero y bajó del objetivo, o se subió el objetivo. Una
            // meta "completada" con menos de lo necesario mentiría.
            goal.reopen();
        }
    }

    private void requireNameAvailable(UUID userId, String name, UUID excludeId) {
        if (goalRepository.existsActiveWithName(userId, name, excludeId)) {
            throw new ConflictException("Ya tienes una meta llamada '%s'".formatted(name));
        }
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
