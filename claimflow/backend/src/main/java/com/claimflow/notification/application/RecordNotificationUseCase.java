package com.claimflow.notification.application;

import com.claimflow.notification.application.port.NotificationRepository;
import com.claimflow.notification.application.port.NotificationSender;
import com.claimflow.notification.domain.Notification;
import com.claimflow.notification.domain.NotificationTemplates;
import com.claimflow.shared.events.ClaimEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

@Service
public class RecordNotificationUseCase {

    private final NotificationRepository notifications;
    private final NotificationSender sender;
    private final Clock clock;

    public RecordNotificationUseCase(NotificationRepository notifications, NotificationSender sender, Clock clock) {
        this.notifications = notifications;
        this.sender = sender;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void handle(UUID eventId, ClaimEvent event) {
        NotificationTemplates.messageFor(event).ifPresent(message -> {
            Notification notification = new Notification(UUID.randomUUID(), eventId, event.claimId(),
                    event.claimNumber(), event.claimantId(), event.eventType(), Notification.Channel.STUB, message,
                    clock.instant());
            notifications.save(notification);
            sender.send(notification);
        });
    }
}
