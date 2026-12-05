package com.claimflow.notification.infrastructure;

import com.claimflow.notification.application.RecordNotificationUseCase;
import com.claimflow.shared.messaging.ClaimEventCodec;
import com.claimflow.shared.messaging.ClaimEventConsumer;
import com.claimflow.shared.messaging.ProcessedEventStore;
import com.claimflow.shared.messaging.Topics;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Listens to the claim events topic and turns each event into a message for the claimant
 * ("Good news: your claim … has been approved"). The messages are shown in the claimant's
 * "Updates" feed ({@code GET /api/v1/notifications/mine}).
 *
 * <p>Real email/SMS sending is stubbed ({@code LoggingNotificationSender} logs ids only, never
 * personal data). Same duplicate-safe pattern and own consumer group as {@code WorkloadProjectionListener}.
 */
@Component
class NotificationListener {

    static final String CONSUMER = "notification";

    private final ClaimEventConsumer consumer;
    private final RecordNotificationUseCase record;

    NotificationListener(ClaimEventCodec codec, ProcessedEventStore processed, TransactionTemplate tx,
                         RecordNotificationUseCase record) {
        this.consumer = new ClaimEventConsumer(CONSUMER, codec, processed, tx);
        this.record = record;
    }

    @KafkaListener(topics = Topics.CLAIM_EVENTS, groupId = CONSUMER)
    void onMessage(String message) {
        consumer.consume(message, decoded -> record.handle(decoded.eventId(), decoded.event()));
    }
}
