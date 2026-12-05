package com.claimflow.notification.application.port;

import com.claimflow.notification.domain.Notification;

/** Delivery port. Email/SMS adapters would implement this; today only a logging stub does. */
public interface NotificationSender {

    void send(Notification notification);
}
