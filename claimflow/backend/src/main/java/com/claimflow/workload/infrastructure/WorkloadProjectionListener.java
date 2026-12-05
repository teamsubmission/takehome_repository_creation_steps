package com.claimflow.workload.infrastructure;

import com.claimflow.shared.messaging.ClaimEventCodec;
import com.claimflow.shared.messaging.ClaimEventConsumer;
import com.claimflow.shared.messaging.ProcessedEventStore;
import com.claimflow.shared.messaging.Topics;
import com.claimflow.workload.application.ProjectClaimEventUseCase;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Listens to the claim events topic and keeps the dashboard table ({@code claim_projection}) up to date.
 *
 * <p>{@code @KafkaListener} makes Spring call {@link #onMessage} for every message on the topic.
 * {@code groupId} is this consumer's name in Kafka. Each group gets its own copy of every message
 * and tracks its own progress, so this listener and {@code NotificationListener} work independently:
 * if notifications fall behind, the dashboards don't.
 *
 * <p>If the handler throws, {@code KafkaConfig} retries (1 s, 2 s, 4 s) and then parks the message
 * on the dead-letter topic {@code claims.claim-events.v1.DLT} for a human to look at.
 */
@Component
class WorkloadProjectionListener {

    static final String CONSUMER = "workload-projection";

    private final ClaimEventConsumer consumer;
    private final ProjectClaimEventUseCase project;

    WorkloadProjectionListener(ClaimEventCodec codec, ProcessedEventStore processed, TransactionTemplate tx,
                               ProjectClaimEventUseCase project) {
        this.consumer = new ClaimEventConsumer(CONSUMER, codec, processed, tx);
        this.project = project;
    }

    @KafkaListener(topics = Topics.CLAIM_EVENTS, groupId = CONSUMER)
    void onMessage(String message) {
        consumer.consume(message, decoded -> project.handle(decoded.event()));
    }
}
