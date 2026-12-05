package com.claimflow.notification.application.port;

import com.claimflow.notification.domain.Notification;

import java.util.List;
import java.util.UUID;

public interface NotificationRepository {

    void save(Notification notification);

    List<Notification> latestFor(UUID claimantId, int limit);
}
