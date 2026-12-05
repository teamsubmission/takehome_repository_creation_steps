package com.claimflow.notification.domain;

import java.time.Instant;
import java.util.UUID;

public record Notification(UUID id, UUID eventId, UUID claimId, String claimNumber, UUID claimantId,
                           String eventType, Channel channel, String message, Instant createdAt) {

    /** Delivery channels. Only STUB exists today: real email/SMS is out of scope (docs/next-steps.md). */
    public enum Channel { STUB }
}
