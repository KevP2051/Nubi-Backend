package com.numi.modules.category.service;

import com.numi.common.enums.TransactionType;
import com.numi.common.exception.BusinessRuleException;
import com.numi.common.exception.ConflictException;
import com.numi.common.exception.ResourceNotFoundException;
import com.numi.modules.category.dto.CreateCategoryRequest;
import com.numi.modules.category.dto.UpdateCategoryRequest;
import com.numi.modules.category.entity.Category;
import com.numi.modules.category.repository.CategoryRepository;
import com.numi.modules.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class CategoryServiceImpl implements CategoryService {

   
    private static final Set<String> PROTECTED_SYSTEM_KEYS = Set.of("SAVINGS", "SAVINGS_WITHDRAWAL");

    private final CategoryRepository categoryRepository;
    private final UserService userService;

    @Override
    public List<Category> list(UUID userId, TransactionType type, boolean includeArchived) {
        return categoryRepository.search(userId, type, includeArchived);
    }

    @Override
    public Category get(UUID userId, UUID categoryId) {
        return categoryRepository.findByIdAndUserId(categoryId, userId)
                .orElseThrow(() -> ResourceNotFoundException.of("Categoría", categoryId));
    }

    @Override
    @Transactional
    public Category create(UUID userId, CreateCategoryRequest request) {
        String name = request.name().trim();

        requireNameAvailable(userId, name, request.type(), null);

        Category category = Category.builder()
                .user(userService.getById(userId))
                .name(name)
                .icon(request.icon().trim())
                .color(normalizeColor(request.color()))
                .type(request.type())
                .systemDefault(false)
                .sortOrder((short) 500)   
                .build();

        return categoryRepository.save(category);
    }

    @Override
    @Transactional
    public Category update(UUID userId, UUID categoryId, UpdateCategoryRequest request) {
        Category category = get(userId, categoryId);
        String name = request.name().trim();

        requireNameAvailable(userId, name, category.getType(), categoryId);

        category.setName(name);
        category.setIcon(request.icon().trim());
        category.setColor(normalizeColor(request.color()));

        return category;
    }

    @Override
    @Transactional
    public void archive(UUID userId, UUID categoryId) {
        Category category = get(userId, categoryId);

        if (category.getSystemKey() != null && PROTECTED_SYSTEM_KEYS.contains(category.getSystemKey())) {
            throw new BusinessRuleException(
                    "La categoría '%s' no se puede archivar porque las metas de ahorro la necesitan. "
                            .formatted(category.getName())
                            + "Puedes renombrarla o cambiarle el color.");
        }

        if (category.isArchived()) {
            return; 
        }

        category.archive();
        log.info("Categoría {} archivada por el usuario {}", categoryId, userId);
    }

    @Override
    @Transactional
    public Category restore(UUID userId, UUID categoryId) {
        Category category = get(userId, categoryId);

        if (!category.isArchived()) {
            return category;
        }

        requireNameAvailable(userId, category.getName(), category.getType(), categoryId);

        category.restore();
        return category;
    }

    @Override
    public Category getBySystemKey(UUID userId, String systemKey) {
        return categoryRepository.findByUserIdAndSystemKey(userId, systemKey)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "El usuario no tiene la categoría de sistema '%s'. Es un dato que se crea al registrarse."
                                .formatted(systemKey)));
    }

    private void requireNameAvailable(UUID userId, String name, TransactionType type, UUID excludeId) {
        if (categoryRepository.existsActiveWithName(userId, name, type, excludeId)) {
            throw new ConflictException(
                    "Ya tienes una categoría de %s llamada '%s'".formatted(
                            type == TransactionType.INCOME ? "ingreso" : "gasto", name));
        }
    }

    private String normalizeColor(String color) {
        return color.trim().toUpperCase(Locale.ROOT);
    }
}
