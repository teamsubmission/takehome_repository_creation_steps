package com.claimflow.claims.application;

import com.claimflow.claims.application.port.ClaimRepository;
import com.claimflow.claims.domain.Claim;

import com.claimflow.shared.domain.Actor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

/** Claimant withdraws a claim nobody has picked up yet. */
@Service
public class WithdrawClaimUseCase {

    private final ClaimLoader loader;
    private final ClaimRepository claims;
    private final Clock clock;

    public WithdrawClaimUseCase(ClaimLoader loader, ClaimRepository claims, Clock clock) {
        this.loader = loader;
        this.claims = claims;
        this.clock = clock;
    }

    @Transactional
    public Claim handle(Actor actor, UUID claimId, String reason) {
        Claim claim = loader.loadVisible(claimId, actor);
        claim.withdraw(actor, reason, clock.instant());
        return claims.save(claim);
    }
}
