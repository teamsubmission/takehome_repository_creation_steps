/**
 * Code used by all modules. This package holds no business features of its own.
 * <ul>
 *   <li>{@code domain}: value types every module uses ({@code Money}, {@code Market}, {@code Actor}) and the
 *       exception types that become 403/404/409/422.</li>
 *   <li>{@code events}: the claim events ({@code ClaimEvent}). This is the contract between the claims module and
 *       the Kafka consumers; see {@code docs/events.md}.</li>
 *   <li>{@code messaging}: the event pipeline: outbox writer, outbox relay to Kafka, duplicate-safe consumers.</li>
 *   <li>{@code security}: JWT validation and the URL to role table ({@code SecurityConfig}); {@code dev} holds the
 *       local demo login.</li>
 *   <li>{@code web}: error responses ({@code ApiExceptionHandler}) and the correlation id put on every request.</li>
 * </ul>
 */
package com.claimflow.shared;
