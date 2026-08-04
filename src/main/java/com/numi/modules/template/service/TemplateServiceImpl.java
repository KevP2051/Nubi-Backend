package com.numi.modules.template.service;

import com.numi.common.enums.TransactionSource;
import com.numi.common.enums.TransactionType;
import com.numi.common.exception.BusinessRuleException;
import com.numi.common.exception.ConflictException;
import com.numi.common.exception.ResourceNotFoundException;
import com.numi.common.sync.SyncEntityType;
import com.numi.common.sync.TombstoneService;
import com.numi.common.util.PeriodUtils;
import com.numi.modules.category.entity.Category;
import com.numi.modules.category.service.CategoryService;
import com.numi.modules.planning.dto.PlanItemRequest;
import com.numi.modules.planning.entity.MonthlyPlan;
import com.numi.modules.planning.service.MonthlyPlanService;
import com.numi.modules.template.dto.ApplyTarget;
import com.numi.modules.template.dto.ApplyTemplateRequest;
import com.numi.modules.template.dto.ApplyTemplateResponse;
import com.numi.modules.template.dto.CreateTemplateRequest;
import com.numi.modules.template.dto.TemplateItemRequest;
import com.numi.modules.template.entity.Template;
import com.numi.modules.template.entity.TemplateItem;
import com.numi.modules.template.repository.TemplateRepository;
import com.numi.modules.transaction.dto.CreateTransactionRequest;
import com.numi.modules.transaction.entity.Transaction;
import com.numi.modules.transaction.service.TransactionService;
import com.numi.modules.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class TemplateServiceImpl implements TemplateService {

    private final TemplateRepository templateRepository;
    private final CategoryService categoryService;
    private final TransactionService transactionService;
    private final MonthlyPlanService planService;
    private final UserService userService;
    private final TombstoneService tombstoneService;

    @Override
    public List<Template> list(UUID userId) {
        return templateRepository.findByUserId(userId);
    }

    @Override
    public Template get(UUID userId, UUID templateId) {
        return templateRepository.findByIdAndUserIdWithItems(templateId, userId)
                .orElseThrow(() -> ResourceNotFoundException.of("Plantilla", templateId));
    }

    @Override
    @Transactional
    public Template create(UUID userId, CreateTemplateRequest request) {
        String name = request.name().trim();
        requireNameAvailable(userId, name, null);

        return templateRepository.save(Template.builder()
                .user(userService.getById(userId))
                .name(name)
                .description(trimToNull(request.description()))
                .icon(request.icon() != null ? request.icon().trim() : "file-text")
                .build());
    }

    @Override
    @Transactional
    public Template update(UUID userId, UUID templateId, CreateTemplateRequest request) {
        Template template = get(userId, templateId);
        String name = request.name().trim();

        requireNameAvailable(userId, name, templateId);

        template.setName(name);
        template.setDescription(trimToNull(request.description()));
        if (request.icon() != null) {
            template.setIcon(request.icon().trim());
        }
        return template;
    }

    @Override
    @Transactional
    public void delete(UUID userId, UUID templateId) {
        templateRepository.delete(get(userId, templateId));

        tombstoneService.record(userId, SyncEntityType.TEMPLATE, templateId);
    }

    @Override
    @Transactional
    public TemplateItem addItem(UUID userId, UUID templateId, TemplateItemRequest request) {
        Template template = get(userId, templateId);
        Category category = requireUsableCategory(userId, request.categoryId());

        TemplateItem item = TemplateItem.builder()
                .category(category)
                .type(category.getType())
                .amount(request.amount())
                .description(request.description().trim())
                .dayOfMonth(request.dayOfMonth())
                .sortOrder((short) template.getItems().size())
                .build();

        template.addItem(item);
        templateRepository.flush();
        return item;
    }

    @Override
    @Transactional
    public TemplateItem updateItem(UUID userId, UUID templateId, UUID itemId, TemplateItemRequest request) {
        Template template = get(userId, templateId);
        TemplateItem item = findItem(template, itemId);
        Category category = requireUsableCategory(userId, request.categoryId());

        item.setCategory(category);
        item.setType(category.getType());
        item.setAmount(request.amount());
        item.setDescription(request.description().trim());
        item.setDayOfMonth(request.dayOfMonth());
        return item;
    }

    @Override
    @Transactional
    public void removeItem(UUID userId, UUID templateId, UUID itemId) {
        Template template = get(userId, templateId);
        template.removeItem(findItem(template, itemId));
    }

    @Override
    @Transactional
    public ApplyTemplateResponse apply(UUID userId, UUID templateId, ApplyTemplateRequest request) {
        Template template = get(userId, templateId);
        YearMonth period = PeriodUtils.parse(request.year(), request.month());

        if (template.getItems().isEmpty()) {
            throw new BusinessRuleException(
                    "La plantilla '%s' no tiene líneas: no hay nada que aplicar.".formatted(template.getName()));
        }

        MonthlyPlan targetPlan = request.target() == ApplyTarget.MONTHLY_PLAN && !request.dryRun()
                ? planService.getByPeriod(userId, period)
                : null;

        Set<UUID> categoriesInPlan = targetPlan != null
                ? targetPlan.getItems().stream()
                        .map(i -> i.getCategory().getId())
                        .collect(java.util.stream.Collectors.toCollection(HashSet::new))
                : new HashSet<>();

        List<ApplyTemplateResponse.AppliedItem> applied = new ArrayList<>();
        List<ApplyTemplateResponse.SkippedItem> skipped = new ArrayList<>();
        BigDecimal totalIncome = BigDecimal.ZERO;
        BigDecimal totalExpense = BigDecimal.ZERO;

        for (TemplateItem item : template.getItems()) {

            BigDecimal amount = resolveAmount(item, request);
            if (amount == null) {
                skipped.add(new ApplyTemplateResponse.SkippedItem(
                        item.getId(), item.getDescription(),
                        "Necesita un importe: la plantilla no fija uno y no se indicó al aplicar"));
                continue;
            }

            if (item.getCategory().isArchived()) {
                skipped.add(new ApplyTemplateResponse.SkippedItem(
                        item.getId(), item.getDescription(),
                        "La categoría '%s' está archivada".formatted(item.getCategory().getName())));
                continue;
            }

            LocalDate date = resolveDate(item, period);
            UUID createdId = null;

            if (!request.dryRun()) {
                createdId = switch (request.target()) {
                    case TRANSACTIONS -> createTransaction(userId, template, item, amount, date).getId();
                    case MONTHLY_PLAN -> createPlanItem(userId, targetPlan, item, amount, categoriesInPlan, skipped);
                };

                if (createdId == null) {
                    continue;
                }
            }

            applied.add(new ApplyTemplateResponse.AppliedItem(
                    item.getId(), createdId,
                    item.getCategory().getId(), item.getCategory().getName(),
                    item.getType(), amount, item.getDescription(), date));

            if (item.getType() == TransactionType.INCOME) {
                totalIncome = totalIncome.add(amount);
            } else {
                totalExpense = totalExpense.add(amount);
            }
        }

        if (!request.dryRun()) {
            log.info("Plantilla {} aplicada a {} ({}): {} creados, {} omitidos",
                    templateId, period, request.target(), applied.size(), skipped.size());
        }

        return new ApplyTemplateResponse(
                request.dryRun(), request.target(),
                period.getYear(), period.getMonthValue(),
                applied, skipped, totalIncome, totalExpense);
    }

    private Transaction createTransaction(UUID userId, Template template, TemplateItem item,
            BigDecimal amount, LocalDate date) {
        return transactionService.create(
                userId,
                new CreateTransactionRequest(
                        item.getCategory().getId(), amount, date, item.getDescription(), null),
                TransactionSource.TEMPLATE,
                template.getId());
    }

    private UUID createPlanItem(UUID userId, MonthlyPlan plan, TemplateItem item,
            BigDecimal amount, Set<UUID> categoriesInPlan,
            List<ApplyTemplateResponse.SkippedItem> skipped) {

        if (!categoriesInPlan.add(item.getCategory().getId())) {
            skipped.add(new ApplyTemplateResponse.SkippedItem(
                    item.getId(), item.getDescription(),
                    "La planificación ya tiene una línea para '%s'".formatted(item.getCategory().getName())));
            return null;
        }

        return planService.addItem(userId, plan.getId(),
                new PlanItemRequest(item.getCategory().getId(), amount, item.getDescription()))
                .getId();
    }

    /**
     * El importe del ítem: el fijo de la plantilla, o el indicado al aplicar.
     *
     * @return null si no hay ninguno de los dos
     */
    private BigDecimal resolveAmount(TemplateItem item, ApplyTemplateRequest request) {
        BigDecimal override = request.amounts().get(item.getId());
        if (override != null) {
            if (override.signum() <= 0) {
                throw new BusinessRuleException(
                        "El importe de '%s' debe ser mayor que cero".formatted(item.getDescription()));
            }
            return override;
        }
        return item.getAmount();
    }

    private LocalDate resolveDate(TemplateItem item, YearMonth period) {
        int day = item.getDayOfMonth() != null ? item.getDayOfMonth() : 1;
        return period.atDay(Math.min(day, period.lengthOfMonth()));
    }

    private Category requireUsableCategory(UUID userId, UUID categoryId) {
        Category category = categoryService.get(userId, categoryId);
        if (category.isArchived()) {
            throw new BusinessRuleException(
                    "La categoría '%s' está archivada.".formatted(category.getName()));
        }
        return category;
    }

    private void requireNameAvailable(UUID userId, String name, UUID excludeId) {
        if (templateRepository.existsWithName(userId, name, excludeId)) {
            throw new ConflictException("Ya tienes una plantilla llamada '%s'".formatted(name));
        }
    }

    private TemplateItem findItem(Template template, UUID itemId) {
        return template.getItems().stream()
                .filter(i -> i.getId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> ResourceNotFoundException.of("Línea de plantilla", itemId));
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
