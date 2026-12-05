/**
 * The event pipeline. Follow it in this order:
 * <ol>
 *   <li>{@code OutboxWriter}: saves events to the {@code outbox_event} table, in the same transaction as the claim.</li>
 *   <li>{@code OutboxRelay}: every 250 ms, publishes unsent rows to Kafka topic {@code claims.claim-events.v1}.</li>
 *   <li>{@code ClaimEventConsumer} + {@code ProcessedEventStore}: duplicate-safe processing on the receiving side.</li>
 *   <li>{@code KafkaConfig}: retries with back-off, then the dead-letter topic {@code ...DLT} for events that keep failing.</li>
 * </ol>
 */
package com.claimflow.shared.messaging;
