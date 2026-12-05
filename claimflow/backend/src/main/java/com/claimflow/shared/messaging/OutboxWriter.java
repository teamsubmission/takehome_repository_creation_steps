package com.claimflow.shared.messaging;

import com.claimflow.shared.events.ClaimEvent;
import com.claimflow.shared.web.CorrelationId;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

/**
 * Step 1 of the event pipeline: saves events into the {@code outbox_event} table.
 *
 * <h2>Why not send straight to Kafka?</h2>
 * Saving the claim (database) and sending the event (Kafka) are two different systems. If we did
 * both directly (a "dual write"), a crash between them would leave them out of sync: an approved
 * claim with no notification, or a notification for an approval that was rolled back.
 *
 * <p>The <b>transactional outbox</b> pattern fixes that. We write the event as a normal row in the same
 * database transaction as the claim change, so the two commit or fail together. A separate job,
 * {@link OutboxRelay}, then copies the rows to Kafka.
 *
 * <p>{@code Propagation.MANDATORY} makes Spring throw if there is no transaction already running.
 * That guards against someone calling this on its own by mistake.
 *
 * <p>Pipeline: {@code OutboxWriter} → outbox_event table → {@link OutboxRelay} → Kafka topic
 * → {@link ClaimEventConsumer} (workload projection + notifications).
 */
@Component
public class OutboxWriter {

    private final JdbcTemplate jdbc;
    private final ClaimEventCodec codec;
    private final Clock clock;

    public OutboxWriter(JdbcTemplate jdbc, ClaimEventCodec codec, Clock clock) {
        this.jdbc = jdbc;
        this.codec = codec;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void append(List<ClaimEvent> events) {
        // The id of the HTTP request that caused these events, so logs can be followed end to end.
        String correlationId = CorrelationId.current();
        for (ClaimEvent event : events) {
            UUID eventId = UUID.randomUUID();   // unique per event; consumers use it to spot duplicates
            // envelope = the event as JSON (see docs/events.md for the format)
            jdbc.update("""
                    insert into outbox_event (event_id, aggregate_id, event_type, envelope, correlation_id, created_at)
                    values (?, ?, ?, cast(? as jsonb), ?, ?)
                    """,
                    eventId, event.claimId(), event.eventType(), codec.encode(event, eventId, correlationId),
                    correlationId, Timestamp.from(clock.instant()));
        }
    }
}
