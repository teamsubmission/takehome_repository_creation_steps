package com.claimflow.shared.events;

import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.Money;
import com.claimflow.shared.domain.ProductType;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Published language of the claims module: the integration events other modules consume.
 * Schema version 1 — see docs/events.md. Additive changes only; breaking changes need a new
 * topic version ({@code claims.claim-events.v2}).
 *
 * <p>{@code sequence} increases by one per event for a given claim, so consumers can drop
 * stale or replayed events without relying on broker ordering alone.
 */
public sealed interface ClaimEvent permits
        ClaimEvent.ClaimSubmitted,
        ClaimEvent.ClaimAssigned,
        ClaimEvent.InformationRequested,
        ClaimEvent.InformationProvided,
        ClaimEvent.ReserveChanged,
        ClaimEvent.ClaimApproved,
        ClaimEvent.ClaimRejected,
        ClaimEvent.ClaimSettled,
        ClaimEvent.ClaimWithdrawn {

    int SCHEMA_VERSION = 1;

    UUID claimId();

    String claimNumber();

    UUID claimantId();

    long sequence();

    Instant occurredAt();

    default String eventType() {
        return getClass().getSimpleName();
    }

    record ClaimSubmitted(UUID claimId, String claimNumber, UUID claimantId, long sequence, Instant occurredAt,
                          UUID policyId, ProductType type, Market market, LocalDate incidentDate,
                          Money reserve) implements ClaimEvent {
    }

    record ClaimAssigned(UUID claimId, String claimNumber, UUID claimantId, long sequence, Instant occurredAt,
                         UUID handlerId) implements ClaimEvent {
    }

    record InformationRequested(UUID claimId, String claimNumber, UUID claimantId, long sequence,
                                Instant occurredAt, UUID requestId, String question) implements ClaimEvent {
    }

    record InformationProvided(UUID claimId, String claimNumber, UUID claimantId, long sequence,
                               Instant occurredAt, UUID requestId) implements ClaimEvent {
    }

    record ReserveChanged(UUID claimId, String claimNumber, UUID claimantId, long sequence, Instant occurredAt,
                          Money previous, Money current, String reason) implements ClaimEvent {
    }

    record ClaimApproved(UUID claimId, String claimNumber, UUID claimantId, long sequence, Instant occurredAt,
                         Money amount) implements ClaimEvent {
    }

    record ClaimRejected(UUID claimId, String claimNumber, UUID claimantId, long sequence, Instant occurredAt,
                         String reasonCode) implements ClaimEvent {
    }

    record ClaimSettled(UUID claimId, String claimNumber, UUID claimantId, long sequence, Instant occurredAt,
                        Money amount) implements ClaimEvent {
    }

    record ClaimWithdrawn(UUID claimId, String claimNumber, UUID claimantId, long sequence, Instant occurredAt)
            implements ClaimEvent {
    }
}
