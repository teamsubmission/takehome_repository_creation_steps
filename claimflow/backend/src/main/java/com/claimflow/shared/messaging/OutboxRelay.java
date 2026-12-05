package com.claimflow.shared.messaging;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Step 2 of the event pipeline: every 250 ms, takes unsent rows from {@code outbox_event},
 * publishes them to the Kafka topic {@code claims.claim-events.v1}, and marks them as sent.
 *
 * <p>Things worth knowing:
 * <ul>
 *   <li><b>Message key = claim id.</b> Kafka keeps messages with the same key in order (same
 *       partition), so the events of one claim always arrive in the order they happened.</li>
 *   <li><b>At-least-once delivery.</b> If the app crashes after sending but before marking the row
 *       as sent, the row is sent again on restart. That is fine: consumers ignore duplicates
 *       (see {@link ClaimEventConsumer}). Losing an event would be worse than sending it twice.</li>
 *   <li><b>{@code FOR UPDATE SKIP LOCKED}.</b> If you run several copies of the app, each locks a
 *       different set of rows, so no event is sent twice by two copies at the same time.</li>
 *   <li><b>Stop at the first failure.</b> If event #5 fails, #6+ wait for the next poll. Otherwise
 *       a later event for a claim could overtake an earlier one.</li>
 *   <li>The metric {@code claimflow.outbox.pending} (at /actuator/prometheus) shows how many are
 *       waiting. If it keeps growing, Kafka is probably down.</li>
 * </ul>
 */
@Component
@ConditionalOnProperty(name = "claimflow.outbox.relay-enabled", havingValue = "true", matchIfMissing = true)
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final Clock clock;
    private final int batchSize;
    private final Duration sendTimeout;

    public OutboxRelay(JdbcTemplate jdbc, KafkaTemplate<String, String> kafka, Clock clock, MeterRegistry meters,
                       @Value("${claimflow.outbox.batch-size:200}") int batchSize,
                       @Value("${claimflow.outbox.send-timeout:10s}") Duration sendTimeout) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.clock = clock;
        this.batchSize = batchSize;
        this.sendTimeout = sendTimeout;
        Gauge.builder("claimflow.outbox.pending", this::pendingCount)
                .description("Outbox rows not yet published to Kafka")
                .register(meters);
    }

    private record Row(long id, UUID eventId, UUID aggregateId, String eventType, String envelope,
                       String correlationId) {
    }

    @Scheduled(fixedDelayString = "${claimflow.outbox.poll-interval:250ms}")
    @Transactional
    public void relay() {
        // 1. Lock up to batchSize unsent rows, oldest first.
        List<Row> rows = jdbc.query("""
                select id, event_id, aggregate_id, event_type, envelope::text, correlation_id
                from outbox_event
                where published_at is null
                order by id
                limit ?
                for update skip locked
                """,
                (rs, i) -> new Row(rs.getLong(1), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
                        rs.getString(4), rs.getString(5), rs.getString(6)),
                batchSize);
        if (rows.isEmpty()) {
            return;
        }

        // 2. Send them all (Kafka batches them on the network), then wait for each acknowledgement in order.
        List<CompletableFuture<SendResult<String, String>>> sends = new ArrayList<>(rows.size());
        for (Row row : rows) {
            sends.add(kafka.send(toRecord(row)));
        }

        Timestamp now = Timestamp.from(clock.instant());
        int published = 0;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            try {
                sends.get(i).get(sendTimeout.toMillis(), TimeUnit.MILLISECONDS);  // wait for Kafka's "got it"
                // 3. Kafka confirmed: mark the row as sent (committed together when this method returns).
                jdbc.update("update outbox_event set published_at = ?, attempts = attempts + 1 where id = ?", now, row.id());
                published++;
            } catch (ExecutionException | TimeoutException e) {
                // Failed: remember the error, leave the row unsent, and stop so order is kept. Retried next poll.
                jdbc.update("update outbox_event set attempts = attempts + 1, last_error = ? where id = ?",
                        String.valueOf(e.getMessage()), row.id());
                log.warn("Outbox publish failed for event {} ({}); will retry", row.eventId(), row.eventType(), e);
                break;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        log.debug("Outbox relayed {}/{} events", published, rows.size());
    }

    private static ProducerRecord<String, String> toRecord(Row row) {
        ProducerRecord<String, String> record =
                new ProducerRecord<>(Topics.CLAIM_EVENTS, row.aggregateId().toString(), row.envelope());
        record.headers().add(Topics.HEADER_EVENT_ID, bytes(row.eventId().toString()));
        record.headers().add(Topics.HEADER_EVENT_TYPE, bytes(row.eventType()));
        if (row.correlationId() != null) {
            record.headers().add(Topics.HEADER_CORRELATION_ID, bytes(row.correlationId()));
        }
        return record;
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private double pendingCount() {
        Long count = jdbc.queryForObject("select count(*) from outbox_event where published_at is null", Long.class);
        return count == null ? 0 : count;
    }
}
