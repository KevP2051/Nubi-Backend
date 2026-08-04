package com.numi.modules.category.repository;

import com.numi.common.enums.TransactionType;
import com.numi.modules.category.entity.Category;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CategoryRepository extends JpaRepository<Category, UUID> {

    Optional<Category> findByIdAndUserId(UUID id, UUID userId);

    @Query("""
            SELECT c FROM Category c
             WHERE c.user.id = :userId
               AND (:type IS NULL OR c.type = :type)
               AND (:includeArchived = TRUE OR c.archivedAt IS NULL)
             ORDER BY c.type, c.sortOrder, lower(c.name)
            """)
    List<Category> search(@Param("userId") UUID userId,
                          @Param("type") TransactionType type,
                          @Param("includeArchived") boolean includeArchived);

    @Query("""
            SELECT COUNT(c) > 0 FROM Category c
             WHERE c.user.id = :userId
               AND lower(c.name) = lower(:name)
               AND c.type = :type
               AND c.archivedAt IS NULL
               AND (:excludeId IS NULL OR c.id <> :excludeId)
            """)
    boolean existsActiveWithName(@Param("userId") UUID userId,
                                 @Param("name") String name,
                                 @Param("type") TransactionType type,
                                 @Param("excludeId") UUID excludeId);

    Optional<Category> findByUserIdAndSystemKey(UUID userId, String systemKey);

    long countByUserId(UUID userId);
}
