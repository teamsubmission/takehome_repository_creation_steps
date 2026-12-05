package com.claimflow.claims.application;

import com.claimflow.claims.application.port.ClaimRepository;
import com.claimflow.claims.domain.Claim;
import java.math.BigDecimal;
import com.claimflow.shared.domain.Actor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

/** Assigned handler adjusts the case reserve; recorded as a reserve movement and a ReserveChanged event. */
@Service
public class ChangeReserveUseCase {

    private final ClaimLoader loader;
    private final ClaimRepository claims;
    private final Clock clock;

    public ChangeReserveUseCase(ClaimLoader loader, ClaimRepository claims, Clock clock) {
        this.loader = loader;
        this.claims = claims;
        this.clock = clock;
    }

    @Transactional
    public Claim handle(Actor actor, UUID claimId, BigDecimal amount, String reason) {
        Claim claim = loader.loadVisible(claimId, actor);
        claim.changeReserve(actor, amount, reason, clock.instant());
        return claims.save(claim);
    }
}
