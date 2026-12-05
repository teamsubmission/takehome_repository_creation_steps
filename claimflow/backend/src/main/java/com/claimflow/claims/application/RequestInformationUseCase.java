package com.claimflow.claims.application;

import com.claimflow.claims.application.port.ClaimRepository;
import com.claimflow.claims.domain.Claim;
import com.claimflow.claims.domain.InformationRequest;
import com.claimflow.shared.domain.Actor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

/** Assigned handler asks the claimant a question; the claim waits in AWAITING_INFORMATION. */
@Service
public class RequestInformationUseCase {

    private final ClaimLoader loader;
    private final ClaimRepository claims;
    private final Clock clock;

    public RequestInformationUseCase(ClaimLoader loader, ClaimRepository claims, Clock clock) {
        this.loader = loader;
        this.claims = claims;
        this.clock = clock;
    }

    public record Result(Claim claim, InformationRequest request) {
    }

    @Transactional
    public Result handle(Actor actor, UUID claimId, String question) {
        Claim claim = loader.loadVisible(claimId, actor);
        InformationRequest request = claim.requestInformation(actor, UUID.randomUUID(), question, clock.instant());
        Claim saved = claims.save(claim);
        return new Result(saved, saved.informationRequest(request.getId()));
    }
}
