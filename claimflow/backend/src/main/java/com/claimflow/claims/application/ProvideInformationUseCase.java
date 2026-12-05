package com.claimflow.claims.application;

import com.claimflow.claims.application.port.ClaimRepository;
import com.claimflow.claims.domain.Claim;

import com.claimflow.shared.domain.Actor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

/** Claimant answers an open information request; the claim returns to review. */
@Service
public class ProvideInformationUseCase {

    private final ClaimLoader loader;
    private final ClaimRepository claims;
    private final Clock clock;

    public ProvideInformationUseCase(ClaimLoader loader, ClaimRepository claims, Clock clock) {
        this.loader = loader;
        this.claims = claims;
        this.clock = clock;
    }

    @Transactional
    public Claim handle(Actor actor, UUID claimId, UUID requestId, String response) {
        Claim claim = loader.loadVisible(claimId, actor);
        claim.provideInformation(actor, requestId, response, clock.instant());
        return claims.save(claim);
    }
}
