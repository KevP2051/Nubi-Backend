package com.numi.modules.notification.service;

import com.numi.modules.notification.entity.Notification;
import com.numi.modules.notification.entity.NotificationPreference;
import com.numi.modules.notification.entity.NotificationType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface NotificationService {

    Page<Notification> list(UUID userId, Boolean read, Pageable pageable);

    long countUnread(UUID userId);

    Notification markRead(UUID userId, UUID notificationId);

    int markAllRead(UUID userId);

    void delete(UUID userId, UUID notificationId);

    List<NotificationPreference> preferences(UUID userId);

    void updatePreference(UUID userId, NotificationType type, boolean enabled);

    /**
     * Emite una notificación si el usuario la quiere y no la tiene ya.
     * <p>
     * <b>Idempotente por {@code dedupeKey}</b>: llamarla dos veces con la misma
     * clave crea una sola. Es lo que permite que los jobs corran a diario sin
     * repetir "llevas el 80% en Restaurantes" hasta fin de mes.
     *
     * @param dedupeKey identidad lógica del aviso, con el período incluido
     * @return true si se creó; false si ya existía o el usuario la desactivó
     */
    boolean notify(UUID userId, NotificationType type, String dedupeKey,
                   String title, String message, Map<String, Object> payload);
}
