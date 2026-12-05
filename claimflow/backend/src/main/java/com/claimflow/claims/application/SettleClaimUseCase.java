package com.claimflow.claims.application;

import com.claimflow.claims.application.port.ClaimRepository;
import com.claimflow.claims.domain.Claim;

import com.claimflow.shared.domain.Actor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

/** Settle an approved claim for its approved amount. Payment execution is out of scope (reference recorded only). */
@Service
public class SettleClaimUseCase {

    private final ClaimLoader loader;
    private final ClaimRepository claims;
    private final Clock clock;

    public SettleClaimUseCase(ClaimLoader loader, ClaimRepository claims, Clock clock) {
        this.loader = loader;
        this.claims = claims;
        this.clock = clock;
    }

    @Transactional
    public Claim handle(Actor actor, UUID claimId, String paymentReference) {
        Claim claim = loader.loadVisible(claimId, actor);
        claim.settle(actor, paymentReference, clock.instant());
        return claims.save(claim);
    }
}
