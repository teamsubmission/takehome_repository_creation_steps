package com.claimflow.workload.domain;

/**
 * The workload module's own view of where a claim is. Deliberately not the claims module's enum:
 * this module knows claims only through events, which keeps it independently deployable.
 */
public enum ClaimStage {
    SUBMITTED,
    UNDER_REVIEW,
    AWAITING_INFORMATION,
    APPROVED,
    REJECTED,
    SETTLED,
    WITHDRAWN;

    /** Carries outstanding liability. */
    public boolean isOpen() {
        return this == SUBMITTED || this == UNDER_REVIEW || this == AWAITING_INFORMATION || this == APPROVED;
    }

    /** Still waiting for a decision — the SLA clock is running. */
    public boolean isAwaitingDecision() {
        return this == SUBMITTED || this == UNDER_REVIEW || this == AWAITING_INFORMATION;
    }
}
