package com.numi.modules.notification.repository;

import com.numi.modules.notification.entity.NotificationPreference;
import com.numi.modules.notification.entity.NotificationType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationPreferenceRepository extends JpaRepository<NotificationPreference, UUID> {

    List<NotificationPreference> findByUserId(UUID userId);

    Optional<NotificationPreference> findByUserIdAndType(UUID userId, NotificationType type);

    @org.springframework.data.jpa.repository.Query("""
            SELECT p.type FROM NotificationPreference p
             WHERE p.user.id = :userId AND p.enabled = FALSE
            """)
    List<NotificationType> findDisabledTypes(@org.springframework.data.repository.query.Param("userId") UUID userId);
}
