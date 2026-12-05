package com.claimflow.claims.domain;

import com.claimflow.shared.domain.Money;

import java.time.Instant;
import java.util.UUID;

/** Reserve history entry — what actuaries and auditors ask for first. */
public record ReserveMovement(Money previous, Money current, String reason, UUID actorId, Instant occurredAt) {
}
