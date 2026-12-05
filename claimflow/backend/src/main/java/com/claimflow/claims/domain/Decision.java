package com.claimflow.claims.domain;

import com.claimflow.shared.domain.Money;

import java.time.Instant;
import java.util.UUID;

/** Outcome of assessment. {@code amount} is set only when approved; {@code reason} only when rejected. */
public record Decision(DecisionOutcome outcome, Money amount, RejectionReason reason, String notes,
                       UUID decidedBy, Instant decidedAt) {
}
