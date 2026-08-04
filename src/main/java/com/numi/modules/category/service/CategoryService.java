package com.numi.modules.category.service;

import com.numi.common.enums.TransactionType;
import com.numi.modules.category.dto.CreateCategoryRequest;
import com.numi.modules.category.dto.UpdateCategoryRequest;
import com.numi.modules.category.entity.Category;

import java.util.List;
import java.util.UUID;

public interface CategoryService {

    List<Category> list(UUID userId, TransactionType type, boolean includeArchived);

    /**
     * @throws com.numi.common.exception.ResourceNotFoundException si no existe
     *         <b>o es de otro usuario</b>
     */
    Category get(UUID userId, UUID categoryId);

    Category create(UUID userId, CreateCategoryRequest request);

    Category update(UUID userId, UUID categoryId, UpdateCategoryRequest request);

    /** Archiva (borrado lógico): el historial sigue apuntando a ella. */
    void archive(UUID userId, UUID categoryId);

    Category restore(UUID userId, UUID categoryId);

    /**
     * Localiza una categoría por su papel funcional, no por su nombre.
     * <p>
     * El usuario puede renombrar "Ahorro" a "Guardadito" —son suyas, decisión
     * #1— así que buscarla por nombre sería frágil. El systemKey sobrevive al
     * renombrado, y por eso la categoría SAVINGS tampoco se puede archivar.
     *
     * @param systemKey hoy solo "SAVINGS"
     * @throws com.numi.common.exception.ResourceNotFoundException si el usuario
     *         no la tiene (no debería pasar: se copia al registrarse)
     */
    Category getBySystemKey(UUID userId, String systemKey);
}
