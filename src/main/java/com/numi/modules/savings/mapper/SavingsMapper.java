package com.numi.modules.savings.mapper;

import com.numi.modules.savings.dto.ContributionResponse;
import com.numi.modules.savings.dto.SavingsGoalResponse;
import com.numi.modules.savings.entity.SavingsContribution;
import com.numi.modules.savings.entity.SavingsGoal;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

@Component
public class SavingsMapper {

    /**
     * @param currentAmount el saldo ya calculado. Se pasa en vez de consultarlo
     *                      aquí para que listar 8 metas no dispare 8 consultas.
     * @param userZone      zona del usuario: "faltan 30 días" depende de qué día
     *                      es HOY para él, no para el servidor en UTC.
     */
    public SavingsGoalResponse toResponse(SavingsGoal goal, BigDecimal currentAmount, ZoneId userZone) {
        BigDecimal target = goal.getTargetAmount();

        BigDecimal remaining = target.subtract(currentAmount).max(BigDecimal.ZERO);

        Long daysRemaining = goal.getTargetDate() != null
                ? ChronoUnit.DAYS.between(LocalDate.now(userZone), goal.getTargetDate())
                : null;

        return new SavingsGoalResponse(
                goal.getId(),
                goal.getName(),
                goal.getDescription(),
                target,
                currentAmount,
                remaining,
                percentOf(currentAmount, target),
                goal.getTargetDate(),
                daysRemaining,
                requiredMonthly(remaining, daysRemaining),
                goal.getIcon(),
                goal.getColor(),
                goal.getStatus(),
                goal.getCompletedAt(),
                goal.getCreatedAt(),
                goal.getUpdatedAt());
    }

    public ContributionResponse toResponse(SavingsContribution contribution) {
        return new ContributionResponse(
                contribution.getId(),
                contribution.getGoal().getId(),
                contribution.getType(),
                contribution.getAmount(),
                contribution.getContributionDate(),
                contribution.getTransaction() != null ? contribution.getTransaction().getId() : null,
                contribution.getNotes(),
                contribution.getCreatedAt());
    }

    /**
     * Cuánto habría que apartar al mes para llegar a tiempo.
     *
     * @return null si no hay fecha, si ya se logró, o si la fecha ya pasó — en
     *         los tres casos la pregunta no tiene respuesta útil
     */
    private BigDecimal requiredMonthly(BigDecimal remaining, Long daysRemaining) {
        if (daysRemaining == null || remaining.signum() == 0 || daysRemaining <= 0) {
            return null;
        }

        BigDecimal months = BigDecimal.valueOf(daysRemaining)
                .divide(BigDecimal.valueOf(30), 4, RoundingMode.CEILING)
                .max(BigDecimal.ONE);

        return remaining.divide(months, 2, RoundingMode.CEILING);
    }

    private BigDecimal percentOf(BigDecimal value, BigDecimal base) {
        if (base == null || base.signum() == 0) {
            return BigDecimal.ZERO;
        }
        return value.multiply(BigDecimal.valueOf(100)).divide(base, 2, RoundingMode.HALF_UP);
    }
}
