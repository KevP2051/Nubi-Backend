package com.numi.modules.sync.service;

import com.numi.common.sync.Tombstone;
import com.numi.common.sync.TombstoneRepository;
import com.numi.common.sync.TombstoneService;
import com.numi.modules.budget.entity.Budget;
import com.numi.modules.budget.mapper.BudgetMapper;
import com.numi.modules.category.entity.Category;
import com.numi.modules.category.mapper.CategoryMapper;
import com.numi.modules.notification.entity.Notification;
import com.numi.modules.notification.mapper.NotificationMapper;
import com.numi.modules.planning.entity.MonthlyPlan;
import com.numi.modules.planning.mapper.MonthlyPlanMapper;
import com.numi.modules.recurring.entity.RecurringOccurrence;
import com.numi.modules.recurring.entity.RecurringTransaction;
import com.numi.modules.recurring.mapper.RecurringMapper;
import com.numi.modules.savings.entity.SavingsContribution;
import com.numi.modules.savings.entity.SavingsGoal;
import com.numi.modules.savings.mapper.SavingsMapper;
import com.numi.modules.savings.service.SavingsService;
import com.numi.modules.sync.dto.SyncChangesResponse;
import com.numi.modules.sync.dto.SyncDeletion;
import com.numi.modules.sync.repository.query.SyncDeltaQueries;
import com.numi.modules.transaction.entity.Transaction;
import com.numi.modules.transaction.mapper.TransactionMapper;
import com.numi.modules.user.mapper.UserMapper;
import com.numi.modules.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SyncServiceImpl implements SyncService {

        private static final int MAX_LIMIT = 2000;
        private static final int MIN_LIMIT = 1;

        private final SyncDeltaQueries queries;
        private final TombstoneRepository tombstoneRepository;
        private final TombstoneService tombstoneService;
        private final SavingsService savingsService;
        private final UserService userService;

        private final CategoryMapper categoryMapper;
        private final TransactionMapper transactionMapper;
        private final MonthlyPlanMapper planMapper;
        private final BudgetMapper budgetMapper;
        private final SavingsMapper savingsMapper;
        private final RecurringMapper recurringMapper;
        private final NotificationMapper notificationMapper;
        private final UserMapper userMapper;

        @Override
        public SyncChangesResponse changes(UUID userId, Instant since, int limit) {
                Instant serverTime = Instant.now();

                if (since != null && since.isBefore(tombstoneService.retentionCutoff())) {
                        return new SyncChangesResponse(serverTime, null, false, true,
                                        SyncChangesResponse.Changes.EMPTY, List.of());
                }

                Instant from = since != null ? since : Instant.EPOCH;
                int size = Math.clamp(limit, MIN_LIMIT, MAX_LIMIT);

                int probe = size + 1;

                Page<Category> categories = page(queries.categories(userId, from, probe), size,
                                Category::getUpdatedAt);
                Page<Transaction> transactions = page(queries.transactions(userId, from, probe), size,
                                Transaction::getUpdatedAt);
                Page<MonthlyPlan> plans = page(queries.plans(userId, from, probe), size,
                                MonthlyPlan::getUpdatedAt);
                Page<Budget> budgets = page(queries.budgets(userId, from, probe), size,
                                Budget::getUpdatedAt);
                Page<SavingsGoal> goals = page(queries.savingsGoals(userId, from, probe), size,
                                SavingsGoal::getUpdatedAt);
                Page<SavingsContribution> contributions = page(queries.contributions(userId, from, probe), size,
                                SavingsContribution::getUpdatedAt);
                Page<RecurringTransaction> recurring = page(queries.recurring(userId, from, probe), size,
                                RecurringTransaction::getUpdatedAt);
                Page<RecurringOccurrence> occurrences = page(queries.occurrences(userId, from, probe), size,
                                RecurringOccurrence::getUpdatedAt);
                Page<Notification> notifications = page(queries.notifications(userId, from, probe), size,
                                Notification::getUpdatedAt);
                Page<Tombstone> deletions = page(
                                tombstoneRepository.findByUserIdAndDeletedAtGreaterThanOrderByDeletedAtAscIdAsc(
                                                userId, from, org.springframework.data.domain.Limit.of(probe)),
                                size, Tombstone::getDeletedAt);

                List<Page<?>> pages = List.of(categories, transactions, plans, budgets, goals,
                                contributions, recurring, occurrences, notifications, deletions);

                Instant nextSince = pages.stream()
                                .map(Page::watermark)
                                .filter(Objects::nonNull)
                                .min(Comparator.naturalOrder())
                                .orElse(serverTime);

                boolean hasMore = pages.stream().anyMatch(Page::truncated);

                return new SyncChangesResponse(
                                serverTime,
                                nextSince,
                                hasMore,
                                false,
                                new SyncChangesResponse.Changes(
                                                map(categories, categoryMapper::toResponse),
                                                map(transactions, transactionMapper::toResponse),
                                                map(plans, planMapper::toResponse),
                                                map(budgets, budgetMapper::toResponse),
                                                goalResponses(userId, goals),
                                                map(contributions, savingsMapper::toResponse),
                                                map(recurring, recurringMapper::toResponse),
                                                map(occurrences, recurringMapper::toResponse),
                                                map(notifications, notificationMapper::toResponse),
                                                queries.preferences(userId, from).map(userMapper::toResponse)
                                                                .orElse(null)),
                                deletions.items().stream()
                                                .map(t -> new SyncDeletion(t.getEntityType(), t.getEntityId(),
                                                                t.getDeletedAt()))
                                                .toList());
        }

        private List<com.numi.modules.savings.dto.SavingsGoalResponse> goalResponses(
                        UUID userId, Page<SavingsGoal> goals) {

                if (goals.items().isEmpty()) {
                        return List.of();
                }
                Map<UUID, BigDecimal> balances = savingsService.balances(userId);
                ZoneId zone = userService.getPreferences(userId).zoneId();

                List<com.numi.modules.savings.dto.SavingsGoalResponse> responses = new ArrayList<>(
                                goals.items().size());
                for (SavingsGoal goal : goals.items()) {
                        responses.add(savingsMapper.toResponse(
                                        goal, balances.getOrDefault(goal.getId(), BigDecimal.ZERO), zone));
                }
                return responses;
        }

        private static <E, R> List<R> map(Page<E> page, Function<E, R> mapper) {
                return page.items().stream().map(mapper).toList();
        }

        /**
         * Recorta la sobre-lectura y calcula hasta dónde llegó.
         *
         * @param watermark instante de la última fila entregada, o null si no se truncó
         */
        private record Page<T>(List<T> items, Instant watermark) {
                boolean truncated() {
                        return watermark != null;
                }
        }

        private <T> Page<T> page(List<T> fetched, int size, Function<T, Instant> clock) {
                if (fetched.size() <= size) {
                        return new Page<>(fetched, null);
                }
                List<T> kept = fetched.subList(0, size);
                return new Page<>(kept, clock.apply(kept.getLast()));
        }
}
