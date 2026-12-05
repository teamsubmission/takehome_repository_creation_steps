package com.claimflow.shared.messaging;

import com.claimflow.shared.events.ClaimEvent;

import java.util.UUID;

/** An event read off the wire together with its envelope metadata. */
public record DecodedEvent(UUID eventId, String correlationId, ClaimEvent event) {
}
