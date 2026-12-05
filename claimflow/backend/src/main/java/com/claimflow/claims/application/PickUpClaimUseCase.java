package com.claimflow.claims.application;

import com.claimflow.claims.application.port.ClaimRepository;
import com.claimflow.claims.domain.Claim;

import com.claimflow.shared.domain.Actor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

/**
 * Use case: a handler picks up (self-assigns) a SUBMITTED claim.
 *
 * <p>Most command use cases follow these three lines: <b>load → ask the domain → save</b>.
 * If two handlers race for the same claim, one commits and the other gets 409, either from the
 * status check or from the version check when saving (optimistic locking).
 */
@Service
public class PickUpClaimUseCase {

    private final ClaimLoader loader;
    private final ClaimRepository claims;
    private final Clock clock;

    public PickUpClaimUseCase(ClaimLoader loader, ClaimRepository claims, Clock clock) {
        this.loader = loader;
        this.claims = claims;
        this.clock = clock;
    }

    @Transactional
    public Claim handle(Actor actor, UUID claimId) {
        Claim claim = loader.loadVisible(claimId, actor);   // 1. load (404 if this user may not see it)
        claim.pickUp(actor, clock.instant());               // 2. domain applies the rules (403/409)
        return claims.save(claim);                          // 3. save claim + event in one transaction
    }
}
