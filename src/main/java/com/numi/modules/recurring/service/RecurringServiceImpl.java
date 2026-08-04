package com.numi.modules.recurring.service;

import com.numi.common.enums.Frequency;
import com.numi.common.enums.TransactionSource;
import com.numi.common.exception.BusinessRuleException;
import com.numi.common.exception.ResourceNotFoundException;
import com.numi.common.sync.SyncEntityType;
import com.numi.common.sync.TombstoneService;
import com.numi.common.util.PeriodUtils;
import com.numi.modules.category.entity.Category;
import com.numi.modules.category.service.CategoryService;
import com.numi.modules.recurring.dto.CreateRecurringRequest;
import com.numi.modules.recurring.dto.UpdateRecurringRequest;
import com.numi.modules.recurring.entity.OccurrenceStatus;
import com.numi.modules.recurring.entity.RecurringOccurrence;
import com.numi.modules.recurring.entity.RecurringTransaction;
import com.numi.modules.recurring.repository.RecurringOccurrenceRepository;
import com.numi.modules.recurring.repository.RecurringTransactionRepository;
import com.numi.modules.transaction.dto.CreateTransactionRequest;
import com.numi.modules.transaction.entity.Transaction;
import com.numi.modules.transaction.service.TransactionService;
import com.numi.modules.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class RecurringServiceImpl implements RecurringService {

    private static final int MAX_OCCURRENCES_PER_RUN = 24;

    private final RecurringTransactionRepository recurringRepository;
    private final RecurringOccurrenceRepository occurrenceRepository;
    private final CategoryService categoryService;
    private final TransactionService transactionService;
    private final UserService userService;
    private final TombstoneService tombstoneService;

    @Override
    public List<RecurringTransaction> list(UUID userId, Boolean active, Frequency frequency) {
        return recurringRepository.search(userId, active, frequency);
    }

    @Override
    public RecurringTransaction get(UUID userId, UUID recurringId) {
        return recurringRepository.findByIdAndUserId(recurringId, userId)
                .orElseThrow(() -> ResourceNotFoundException.of("Recurrencia", recurringId));
    }

    @Override
    @Transactional
    public RecurringTransaction create(UUID userId, CreateRecurringRequest request) {
        Category category = requireUsableCategory(userId, request.categoryId());
        validateEnd(request.startDate(), request.endDate());

        RecurringTransaction rule = RecurringTransaction.builder()
                .user(userService.getById(userId))
                .category(category)
                .type(category.getType())
                .amount(request.amount())
                .description(request.description().trim())
                .notes(trimToNull(request.notes()))
                .frequency(request.frequency())
                .intervalCount(request.intervalCount())
                .startDate(request.startDate())
                .endDate(request.endDate())
                .maxOccurrences(request.maxOccurrences())
                .autoPost(request.autoPost())
                .active(true)
                .build();

        rule.setNextOccurrenceDate(RecurrenceCalculator.firstOccurrence(
                request.startDate(), request.endDate(), request.maxOccurrences()));

        RecurringTransaction saved = recurringRepository.save(rule);
        log.info("Recurrencia {} creada para el usuario {}; primera ocurrencia: {}",
                saved.getId(), userId, saved.getNextOccurrenceDate());
        return saved;
    }

    @Override
    @Transactional
    public RecurringTransaction update(UUID userId, UUID recurringId, UpdateRecurringRequest request) {
        RecurringTransaction rule = get(userId, recurringId);
        Category category = requireUsableCategory(userId, request.categoryId());
        validateEnd(rule.getStartDate(), request.endDate());

        rule.setCategory(category);
        rule.setType(category.getType());
        rule.setAmount(request.amount());
        rule.setDescription(request.description().trim());
        rule.setNotes(trimToNull(request.notes()));
        rule.setFrequency(request.frequency());
        rule.setIntervalCount(request.intervalCount());
        rule.setEndDate(request.endDate());
        rule.setMaxOccurrences(request.maxOccurrences());
        rule.setAutoPost(request.autoPost());

        recalculateNext(rule, rule.getLastGeneratedDate() != null
                ? rule.getLastGeneratedDate()
                : rule.getStartDate().minusDays(1));

        return rule;
    }

    @Override
    @Transactional
    public void delete(UUID userId, UUID recurringId) {
        RecurringTransaction rule = get(userId, recurringId);

        recurringRepository.delete(rule);
        tombstoneService.record(userId, SyncEntityType.RECURRING, recurringId);

        log.info("Recurrencia {} eliminada; sus transacciones se conservan", recurringId);
    }

    @Override
    @Transactional
    public RecurringTransaction setActive(UUID userId, UUID recurringId, boolean active) {
        RecurringTransaction rule = get(userId, recurringId);
        rule.setActive(active);

        if (active) {
            recalculateNext(rule, LocalDate.now(userZone(userId)));
        }
        return rule;
    }

    @Override
    public List<RecurringTransaction> upcoming(UUID userId, int days) {
        LocalDate until = LocalDate.now(userZone(userId)).plusDays(days);
        return recurringRepository.findUpcoming(userId, until);
    }

    @Override
    public List<RecurringOccurrence> occurrences(UUID userId, UUID recurringId, OccurrenceStatus status) {
        get(userId, recurringId); // 404 si no es suya
        return occurrenceRepository.findByRecurring(recurringId, userId, status);
    }

    @Override
    public List<RecurringOccurrence> pendingOccurrences(UUID userId) {
        return occurrenceRepository.findPendingForUser(userId);
    }

    @Override
    @Transactional
    public RecurringOccurrence confirm(UUID userId, UUID occurrenceId) {
        RecurringOccurrence occurrence = occurrenceRepository.findByIdAndUserId(occurrenceId, userId)
                .orElseThrow(() -> ResourceNotFoundException.of("Ocurrencia", occurrenceId));

        if (!occurrence.isPending()) {
            throw new BusinessRuleException(
                    "Esta ocurrencia ya está en estado %s y no se puede confirmar."
                            .formatted(occurrence.getStatus()));
        }

        occurrence.confirm(materialize(userId, occurrence));
        return occurrence;
    }

    @Override
    @Transactional
    public RecurringOccurrence skip(UUID userId, UUID occurrenceId) {
        RecurringOccurrence occurrence = occurrenceRepository.findByIdAndUserId(occurrenceId, userId)
                .orElseThrow(() -> ResourceNotFoundException.of("Ocurrencia", occurrenceId));

        if (!occurrence.isPending()) {
            throw new BusinessRuleException(
                    "Esta ocurrencia ya está en estado %s.".formatted(occurrence.getStatus()));
        }

        occurrence.skip();
        return occurrence;
    }

    @Override
    @Transactional
    public int generateDue(UUID recurringId, LocalDate today) {
        RecurringTransaction rule = recurringRepository.findById(recurringId)
                .orElseThrow(() -> ResourceNotFoundException.of("Recurrencia", recurringId));

        int generated = 0;

        while (rule.isDue(today) && generated < MAX_OCCURRENCES_PER_RUN) {
            LocalDate scheduledDate = rule.getNextOccurrenceDate();

            if (createOccurrence(rule, scheduledDate)) {
                generated++;
            }

            rule.setLastGeneratedDate(scheduledDate);
            rule.setOccurrencesCreated(rule.getOccurrencesCreated() + 1);
            recalculateNext(rule, scheduledDate);

            if (rule.isExhausted()) {
                rule.setActive(false);
                log.info("Recurrencia {} agotada: se desactiva", rule.getId());
                break;
            }
        }

        if (generated > 0) {
            log.info("Recurrencia {}: {} ocurrencia(s) generada(s)", rule.getId(), generated);
        }
        return generated;
    }

    /**
     * Crea una ocurrencia para la fecha dada.
     *
     * @return true si se creó; false si ya existía
     */
    private boolean createOccurrence(RecurringTransaction rule, LocalDate scheduledDate) {
        // Comprobación previa: evita el trabajo en el caso normal. No basta por
        // sí sola — entre este SELECT y el INSERT cabe otro scheduler — de ahí
        // el catch de abajo.
        if (occurrenceRepository.existsByRecurringTransactionIdAndScheduledDate(rule.getId(), scheduledDate)) {
            log.debug("La ocurrencia de {} para {} ya existe: se omite", rule.getId(), scheduledDate);
            return false;
        }

        RecurringOccurrence occurrence = RecurringOccurrence.builder()
                .recurringTransaction(rule)
                .scheduledDate(scheduledDate)
                .status(OccurrenceStatus.PENDING)
                .build();

        try {
            occurrenceRepository.saveAndFlush(occurrence);
        } catch (DataIntegrityViolationException e) {
            log.debug("Carrera al generar la ocurrencia de {} para {}: ya la creó otro",
                    rule.getId(), scheduledDate);
            return false;
        }

        if (rule.isAutoPost()) {
            occurrence.confirm(materialize(rule.getUser().getId(), occurrence));
        }
        return true;
    }

    private Transaction materialize(UUID userId, RecurringOccurrence occurrence) {
        RecurringTransaction rule = occurrence.getRecurringTransaction();

        // Vía TransactionService, no del repositorio: es el único punto por el
        // que se escribe en el balance, y así hereda todas sus reglas.
        return transactionService.create(
                userId,
                new CreateTransactionRequest(
                        rule.getCategory().getId(),
                        rule.getAmount(),
                        occurrence.getScheduledDate(),
                        rule.getDescription(),
                        rule.getNotes()),
                TransactionSource.RECURRING,
                rule.getId()); // sourceReferenceId: de qué regla salió
    }

    private void recalculateNext(RecurringTransaction rule, LocalDate after) {
        LocalDate next = RecurrenceCalculator.nextAfter(
                rule.getStartDate(),
                rule.getFrequency(),
                rule.getIntervalCount(),
                rule.getOccurrencesCreated() - 1,
                after,
                rule.getEndDate(),
                rule.getMaxOccurrences());

        rule.setNextOccurrenceDate(next);
    }

    private Category requireUsableCategory(UUID userId, UUID categoryId) {
        Category category = categoryService.get(userId, categoryId);
        if (category.isArchived()) {
            throw new BusinessRuleException(
                    "La categoría '%s' está archivada.".formatted(category.getName()));
        }
        return category;
    }

    private void validateEnd(LocalDate startDate, LocalDate endDate) {
        if (endDate != null && endDate.isBefore(startDate)) {
            throw new BusinessRuleException("La fecha de fin no puede ser anterior a la de inicio");
        }
    }

    private java.time.ZoneId userZone(UUID userId) {
        return userService.getPreferences(userId).zoneId();
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
