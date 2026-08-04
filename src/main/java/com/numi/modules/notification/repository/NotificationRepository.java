package com.numi.modules.notification.repository;

import com.numi.modules.notification.entity.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    Optional<Notification> findByIdAndUserId(UUID id, UUID userId);

    /**
     * @param read null = todas; true = leídas; false = sin leer
     */
    @Query("""
            SELECT n FROM Notification n
             WHERE n.user.id = :userId
               AND (:read IS NULL
                    OR (:read = TRUE AND n.readAt IS NOT NULL)
                    OR (:read = FALSE AND n.readAt IS NULL))
             ORDER BY n.createdAt DESC
            """)
    Page<Notification> search(@Param("userId") UUID userId, @Param("read") Boolean read, Pageable pageable);

    /** El contador de la campana. Se apoya en el índice parcial idx_notifications_user_unread. */
    @Query("SELECT COUNT(n) FROM Notification n WHERE n.user.id = :userId AND n.readAt IS NULL")
    long countUnread(@Param("userId") UUID userId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Notification n SET n.readAt = :now WHERE n.user.id = :userId AND n.readAt IS NULL")
    int markAllRead(@Param("userId") UUID userId, @Param("now") Instant now);

    boolean existsByUserIdAndDedupeKey(UUID userId, String dedupeKey);
}
