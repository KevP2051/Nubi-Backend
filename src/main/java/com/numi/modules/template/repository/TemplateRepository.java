package com.numi.modules.template.repository;

import com.numi.modules.template.entity.Template;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TemplateRepository extends JpaRepository<Template, UUID> {

        @Query("""
                        SELECT t FROM Template t
                          LEFT JOIN FETCH t.items i
                          LEFT JOIN FETCH i.category
                         WHERE t.id = :id AND t.user.id = :userId
                        """)
        Optional<Template> findByIdAndUserIdWithItems(@Param("id") UUID id, @Param("userId") UUID userId);

        @Query("SELECT t FROM Template t WHERE t.user.id = :userId ORDER BY lower(t.name)")
        List<Template> findByUserId(@Param("userId") UUID userId);

        @Query("""
                        SELECT COUNT(t) > 0 FROM Template t
                         WHERE t.user.id = :userId
                           AND lower(t.name) = lower(:name)
                           AND (:excludeId IS NULL OR t.id <> :excludeId)
                        """)
        boolean existsWithName(@Param("userId") UUID userId,
                        @Param("name") String name,
                        @Param("excludeId") UUID excludeId);
}
