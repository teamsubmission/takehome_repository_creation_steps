package com.claimflow.claims.application;

import com.claimflow.claims.domain.ClaimStatus;
import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.ProductType;

import java.time.LocalDate;
import java.util.UUID;

/** All filters are optional (null = not filtered). Dates are inclusive, interpreted in UTC. */
public record ClaimSearchCriteria(Market market, ClaimStatus status, ProductType type, UUID assigneeId,
                                  boolean unassignedOnly, UUID claimantId, LocalDate reportedFrom,
                                  LocalDate reportedTo, String text) {

    public static ClaimSearchCriteria forClaimant(UUID claimantId) {
        return new ClaimSearchCriteria(null, null, null, null, false, claimantId, null, null, null);
    }
}
