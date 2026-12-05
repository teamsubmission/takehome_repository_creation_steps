package com.claimflow.claims.application.port;

import com.claimflow.claims.domain.Claim;
import com.claimflow.claims.domain.ClaimNumber;
import com.claimflow.shared.domain.Market;

import java.util.Optional;
import java.util.UUID;

/** Outbound port for the Claim aggregate. */
public interface ClaimRepository {

    Optional<Claim> findById(UUID id);

    /**
     * Persists the aggregate and appends its pending events to the transactional outbox in the
     * caller's transaction. Throws on optimistic-lock conflict. Returns the claim as stored.
     */
    Claim save(Claim claim);

    /** Next gap-free number for the market and year; participates in the caller's transaction. */
    ClaimNumber nextClaimNumber(Market market, int year);

    long count();
}
