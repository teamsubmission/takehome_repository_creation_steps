package com.claimflow.shared.messaging;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;

/**
 * The "have I already handled this event?" list: the {@code processed_event} table, one row per
 * (event id, consumer name).
 *
 * <p>It must run in the same transaction as the consumer's work ({@code MANDATORY}), so that
 * "marked as processed" and "work done" are saved together or not at all.
 */
@Component
public class ProcessedEventStore {

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public ProcessedEventStore(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** @return true if this is the first time {@code consumer} sees {@code eventId}; false for a duplicate. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean markProcessed(UUID eventId, String consumer) {
        // "on conflict do nothing": a duplicate inserts 0 rows instead of failing. One atomic statement
        // means two threads handling the same event at once can't both think they were first.
        int inserted = jdbc.update("""
                insert into processed_event (event_id, consumer, processed_at) values (?, ?, ?)
                on conflict (event_id, consumer) do nothing
                """, eventId, consumer, Timestamp.from(clock.instant()));
        return inserted == 1;
    }
}
