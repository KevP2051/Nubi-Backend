package com.numi.modules.notification.service;

import com.numi.common.exception.ResourceNotFoundException;
import com.numi.common.sync.SyncEntityType;
import com.numi.common.sync.TombstoneService;
import com.numi.modules.notification.entity.Notification;
import com.numi.modules.notification.entity.NotificationPreference;
import com.numi.modules.notification.entity.NotificationType;
import com.numi.modules.notification.repository.NotificationPreferenceRepository;
import com.numi.modules.notification.repository.NotificationRepository;
import com.numi.modules.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class NotificationServiceImpl implements NotificationService {

    private final NotificationRepository notificationRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final UserService userService;
    private final TombstoneService tombstoneService;

    
    @Override
    public Page<Notification> list(UUID userId, Boolean read, Pageable pageable) {
        return notificationRepository.search(userId, read, pageable);
    }

    @Override
    public long countUnread(UUID userId) {
        return notificationRepository.countUnread(userId);
    }

    @Override
    @Transactional
    public Notification markRead(UUID userId, UUID notificationId) {
        Notification notification = notificationRepository.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> ResourceNotFoundException.of("Notificación", notificationId));
        notification.markRead();
        return notification;
    }

    @Override
    @Transactional
    public int markAllRead(UUID userId) {
        return notificationRepository.markAllRead(userId, Instant.now());
    }

    @Override
    @Transactional
    public void delete(UUID userId, UUID notificationId) {
        notificationRepository.delete(notificationRepository.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> ResourceNotFoundException.of("Notificación", notificationId)));

        tombstoneService.record(userId, SyncEntityType.NOTIFICATION, notificationId);
    }


    @Override
    public List<NotificationPreference> preferences(UUID userId) {
        return preferenceRepository.findByUserId(userId);
    }

    @Override
    @Transactional
    public void updatePreference(UUID userId, NotificationType type, boolean enabled) {
        preferenceRepository.findByUserIdAndType(userId, type)
                .ifPresentOrElse(
                        existing -> existing.setEnabled(enabled),
                        () -> preferenceRepository.save(NotificationPreference.builder()
                                .user(userService.getById(userId))
                                .type(type)
                                .enabled(enabled)
                                .build()));
    }

    @Override
    @Transactional
    public boolean notify(UUID userId, NotificationType type, String dedupeKey,
                          String title, String message, Map<String, Object> payload) {

        if (isDisabled(userId, type)) {
            return false;
        }

        if (notificationRepository.existsByUserIdAndDedupeKey(userId, dedupeKey)) {
            return false;
        }

        try {
            notificationRepository.saveAndFlush(Notification.builder()
                    .user(userService.getById(userId))
                    .type(type)
                    .title(title)
                    .message(message)
                    .payload(payload)
                    .dedupeKey(dedupeKey)
                    .build());
            return true;

        } catch (DataIntegrityViolationException e) {
            log.debug("Notificación duplicada descartada: usuario {} clave {}", userId, dedupeKey);
            return false;
        }
    }

    private boolean isDisabled(UUID userId, NotificationType type) {
        return preferenceRepository.findByUserIdAndType(userId, type)
                .map(p -> !p.isEnabled())
                .orElse(false);
    }
}
