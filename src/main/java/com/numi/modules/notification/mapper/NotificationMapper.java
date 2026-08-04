package com.numi.modules.notification.mapper;

import com.numi.modules.notification.dto.NotificationResponse;
import com.numi.modules.notification.entity.Notification;
import org.springframework.stereotype.Component;

@Component
public class NotificationMapper {

    public NotificationResponse toResponse(Notification n) {
        return new NotificationResponse(
                n.getId(), n.getType(), n.getTitle(), n.getMessage(),
                n.getPayload(), n.isRead(), n.getReadAt(), n.getCreatedAt());
    }
}
