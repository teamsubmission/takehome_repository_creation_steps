package com.claimflow.workload.domain;

import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.Money;
import com.claimflow.shared.domain.ProductType;
import com.claimflow.shared.events.ClaimEvent;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Read-model row for one claim, folded from its event stream. Pure state transitions, no I/O.
 * Events at or below {@code lastSequence} are ignored, so redelivery and replays are harmless.
 */
public final class ProjectedClaim {

    private final UUID claimId;
    private final String claimNumber;
    private final Market market;
    private final ProductType type;
    private final Instant submittedAt;
    private ClaimStage stage;
    private UUID handlerId;
    private Money reserve;
    private Instant decidedAt;
    private Instant closedAt;
    private long lastSequence;
    private Instant lastEventAt;

    public ProjectedClaim(UUID claimId, String claimNumber, Market market, ProductType type, Instant submittedAt,
                          ClaimStage stage, UUID handlerId, Money reserve, Instant decidedAt, Instant closedAt,
                          long lastSequence, Instant lastEventAt) {
        this.claimId = Objects.requireNonNull(claimId);
        this.claimNumber = Objects.requireNonNull(claimNumber);
        this.market = Objects.requireNonNull(market);
        this.type = Objects.requireNonNull(type);
        this.submittedAt = Objects.requireNonNull(submittedAt);
        this.stage = Objects.requireNonNull(stage);
        this.handlerId = handlerId;
        this.reserve = Objects.requireNonNull(reserve);
        this.decidedAt = decidedAt;
        this.closedAt = closedAt;
        this.lastSequence = lastSequence;
        this.lastEventAt = Objects.requireNonNull(lastEventAt);
    }

    public static ProjectedClaim start(ClaimEvent.ClaimSubmitted e) {
        return new ProjectedClaim(e.claimId(), e.claimNumber(), e.market(), e.type(), e.occurredAt(),
                ClaimStage.SUBMITTED, null, e.reserve(), null, null, e.sequence(), e.occurredAt());
    }

    /** @return false if the event was stale (already applied) and nothing changed. */
    public boolean apply(ClaimEvent event) {
        if (event.sequence() <= lastSequence) {
            return false;
        }
        if (event instanceof ClaimEvent.ClaimAssigned e) {
            stage = ClaimStage.UNDER_REVIEW;
            handlerId = e.handlerId();
        } else if (event instanceof ClaimEvent.InformationRequested) {
            stage = ClaimStage.AWAITING_INFORMATION;
        } else if (event instanceof ClaimEvent.InformationProvided) {
            stage = ClaimStage.UNDER_REVIEW;
        } else if (event instanceof ClaimEvent.ReserveChanged e) {
            reserve = e.current();
        } else if (event instanceof ClaimEvent.ClaimApproved e) {
            stage = ClaimStage.APPROVED;
            reserve = e.amount();
            decidedAt = e.occurredAt();
        } else if (event instanceof ClaimEvent.ClaimRejected e) {
            stage = ClaimStage.REJECTED;
            reserve = Money.zero(reserve.currency());
            decidedAt = e.occurredAt();
            closedAt = e.occurredAt();
        } else if (event instanceof ClaimEvent.ClaimSettled e) {
            stage = ClaimStage.SETTLED;
            reserve = Money.zero(reserve.currency());
            closedAt = e.occurredAt();
        } else if (event instanceof ClaimEvent.ClaimWithdrawn e) {
            stage = ClaimStage.WITHDRAWN;
            reserve = Money.zero(reserve.currency());
            closedAt = e.occurredAt();
        }
        // ClaimSubmitted for an existing row is a replay of the first event: only the sequence check applies.
        lastSequence = event.sequence();
        lastEventAt = event.occurredAt();
        return true;
    }

    public UUID getClaimId() { return claimId; }
    public String getClaimNumber() { return claimNumber; }
    public Market getMarket() { return market; }
    public ProductType getType() { return type; }
    public Instant getSubmittedAt() { return submittedAt; }
    public ClaimStage getStage() { return stage; }
    public UUID getHandlerId() { return handlerId; }
    public Money getReserve() { return reserve; }
    public Instant getDecidedAt() { return decidedAt; }
    public Instant getClosedAt() { return closedAt; }
    public long getLastSequence() { return lastSequence; }
    public Instant getLastEventAt() { return lastEventAt; }
}
