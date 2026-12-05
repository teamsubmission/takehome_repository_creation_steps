package com.claimflow.notification.application;

import com.claimflow.notification.application.port.NotificationRepository;
import com.claimflow.notification.domain.Notification;
import com.claimflow.shared.domain.ActionForbiddenException;
import com.claimflow.shared.domain.Actor;
import com.claimflow.shared.domain.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class ListMyNotificationsUseCase {

    static final int LIMIT = 50;

    private final NotificationRepository notifications;

    public ListMyNotificationsUseCase(NotificationRepository notifications) {
        this.notifications = notifications;
    }

    public List<Notification> handle(Actor actor) {
        if (!actor.is(Role.CLAIMANT)) {
            throw new ActionForbiddenException("ROLE_NOT_PERMITTED", "Notifications are for claimants");
        }
        return notifications.latestFor(actor.id(), LIMIT);
    }
}
