package com.claimflow.notification.infrastructure;

import com.claimflow.notification.application.port.NotificationSender;
import com.claimflow.notification.domain.Notification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Stub delivery. Logs identifiers only — never the message body, names or contact details. */
@Component
class LoggingNotificationSender implements NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingNotificationSender.class);

    @Override
    public void send(Notification n) {
        log.info("Notification {} queued via {} for claim {} ({})", n.id(), n.channel(), n.claimNumber(), n.eventType());
    }
}
