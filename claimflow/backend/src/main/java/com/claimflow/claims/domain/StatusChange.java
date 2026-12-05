package com.claimflow.claims.domain;

import java.time.Instant;
import java.util.UUID;

/** One entry in the claim's audit trail. {@code from} is null for the initial submission. */
public record StatusChange(ClaimStatus from, ClaimStatus to, UUID actorId, String reason, Instant occurredAt) {
}
