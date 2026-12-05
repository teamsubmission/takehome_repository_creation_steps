package com.claimflow.shared.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Consumer;

/**
 * Step 3 of the event pipeline: shared logic for every Kafka consumer, making it safe to receive
 * the same event twice ("idempotent consumer").
 *
 * <p>Kafka (and our outbox) deliver <i>at least once</i>, so a duplicate can arrive. For each message:
 * <ol>
 *   <li>Decode the JSON into a {@code ClaimEvent}. Unreadable JSON goes straight to the
 *       dead-letter topic (see {@code KafkaConfig}).</li>
 *   <li>In ONE database transaction: insert (eventId, consumerName) into {@code processed_event}.
 *       If that row already exists we have seen this event, so skip it. Otherwise run the handler
 *       (e.g. update the dashboard projection or create a notification).</li>
 * </ol>
 * Because the "seen it" row and the side effect commit together, a crash can never leave one without
 * the other. Each consumer has its own name, so the workload and notification consumers each
 * process every event once.
 *
 * <p>Used by {@code WorkloadProjectionListener} and {@code NotificationListener}.
 */
public final class ClaimEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(ClaimEventConsumer.class);

    private final String name;
    private final ClaimEventCodec codec;
    private final ProcessedEventStore processed;
    private final TransactionTemplate tx;

    public ClaimEventConsumer(String name, ClaimEventCodec codec, ProcessedEventStore processed, TransactionTemplate tx) {
        this.name = name;
        this.codec = codec;
        this.processed = processed;
        this.tx = tx;
    }

    public void consume(String message, Consumer<DecodedEvent> handler) {
        DecodedEvent decoded = codec.decode(message);
        tx.executeWithoutResult(status -> {
            if (!processed.markProcessed(decoded.eventId(), name)) {
                log.info("Skipping duplicate event {} ({}) for consumer {}", decoded.eventId(),
                        decoded.event().eventType(), name);
                return;
            }
            handler.accept(decoded);
        });
    }
}
