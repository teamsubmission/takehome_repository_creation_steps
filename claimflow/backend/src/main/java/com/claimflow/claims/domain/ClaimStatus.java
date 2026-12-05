package com.claimflow.claims.domain;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * The statuses a claim can be in, and which moves between them are allowed (a "state machine").
 *
 * <pre>
 *                 ┌──────────── WITHDRAWN (claimant gave up)
 *                 │
 *   SUBMITTED ────┴──> UNDER_REVIEW ──> APPROVED ──> SETTLED (paid)
 *                        │    ▲   │
 *    handler asks a      ▼    │   └──> REJECTED
 *    question:   AWAITING_INFORMATION
 * </pre>
 *
 * The {@code ALLOWED} table below is the ONLY place these arrows are defined. To add a new
 * status, add it here and every check in {@link Claim} follows. REJECTED, SETTLED and WITHDRAWN
 * have no arrows out: they are final.
 */
public enum ClaimStatus {
    SUBMITTED,
    UNDER_REVIEW,
    AWAITING_INFORMATION,
    APPROVED,
    REJECTED,
    SETTLED,
    WITHDRAWN;

    private static final Map<ClaimStatus, Set<ClaimStatus>> ALLOWED = new EnumMap<>(ClaimStatus.class);

    static {
        ALLOWED.put(SUBMITTED, EnumSet.of(UNDER_REVIEW, WITHDRAWN));
        ALLOWED.put(UNDER_REVIEW, EnumSet.of(AWAITING_INFORMATION, APPROVED, REJECTED));
        ALLOWED.put(AWAITING_INFORMATION, EnumSet.of(UNDER_REVIEW));
        ALLOWED.put(APPROVED, EnumSet.of(SETTLED));
        ALLOWED.put(REJECTED, EnumSet.noneOf(ClaimStatus.class));
        ALLOWED.put(SETTLED, EnumSet.noneOf(ClaimStatus.class));
        ALLOWED.put(WITHDRAWN, EnumSet.noneOf(ClaimStatus.class));
    }

    public boolean canTransitionTo(ClaimStatus target) {
        return ALLOWED.get(this).contains(target);
    }

    /** Open claims carry outstanding liability (their reserve counts towards exposure). */
    public boolean isOpen() {
        return this == SUBMITTED || this == UNDER_REVIEW || this == AWAITING_INFORMATION || this == APPROVED;
    }

    public boolean isTerminal() {
        return ALLOWED.get(this).isEmpty();
    }
}
