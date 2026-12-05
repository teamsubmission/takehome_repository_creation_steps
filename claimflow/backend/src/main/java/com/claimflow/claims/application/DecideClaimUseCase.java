package com.claimflow.claims.application;

import com.claimflow.claims.application.port.ClaimRepository;
import com.claimflow.claims.domain.Claim;
import com.claimflow.shared.domain.Actor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/** Approve (amount within cover) or reject (reason code required) a claim under review. */
@Service
public class DecideClaimUseCase {

    private final ClaimLoader loader;
    private final ClaimRepository claims;
    private final Clock clock;

    public DecideClaimUseCase(ClaimLoader loader, ClaimRepository claims, Clock clock) {
        this.loader = loader;
        this.claims = claims;
        this.clock = clock;
    }

    @Transactional
    public Claim handle(Actor actor, UUID claimId, DecideClaimCommand command) {
        Claim claim = loader.loadVisible(claimId, actor);
        Instant now = clock.instant();
        switch (command.outcome()) {
            case APPROVED -> claim.approve(actor, command.amount(), command.notes(), now);
            case REJECTED -> claim.reject(actor, command.reason(), command.notes(), now);
        }
        return claims.save(claim);
    }
}
