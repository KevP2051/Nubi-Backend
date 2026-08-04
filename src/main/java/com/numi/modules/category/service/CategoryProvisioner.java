package com.numi.modules.category.service;

import com.numi.common.event.UserRegisteredEvent;
import com.numi.modules.category.entity.Category;
import com.numi.modules.category.entity.DefaultCategory;
import com.numi.modules.category.repository.CategoryRepository;
import com.numi.modules.category.repository.DefaultCategoryRepository;
import com.numi.modules.user.entity.User;
import com.numi.modules.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class CategoryProvisioner {

    private final DefaultCategoryRepository defaultCategoryRepository;
    private final CategoryRepository categoryRepository;
    private final UserService userService;

    @EventListener
    public void onUserRegistered(UserRegisteredEvent event) {
        User user = userService.getById(event.userId());

        List<DefaultCategory> catalog = defaultCategoryRepository.findAllByOrderByTypeAscSortOrderAsc();

        if (catalog.isEmpty()) {
            log.error("El catálogo default_categories está vacío: el usuario {} se queda sin categorías", user.getId());
            return;
        }

        List<Category> categories = catalog.stream()
                .map(template -> Category.builder()
                        .user(user)
                        .name(template.getName())
                        .icon(template.getIcon())
                        .color(template.getColor())
                        .type(template.getType())
                        .systemKey(template.getSystemKey())
                        .sortOrder(template.getSortOrder())
                        .systemDefault(true)
                        .build())
                .toList();

        categoryRepository.saveAll(categories);
        log.info("Copiadas {} categorías por defecto al usuario {}", categories.size(), user.getId());
    }
}
