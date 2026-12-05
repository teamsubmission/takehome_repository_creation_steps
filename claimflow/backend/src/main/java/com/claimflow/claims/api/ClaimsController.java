package com.claimflow.claims.api;

import com.claimflow.claims.application.GetClaimUseCase;
import com.claimflow.contract.api.ClaimsApi;
import com.claimflow.contract.model.ClaimDetail;
import com.claimflow.contract.model.InformationRequest;
import com.claimflow.shared.domain.Actor;
import com.claimflow.shared.security.CurrentActor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.util.UUID;

@RestController
public class ClaimsController implements ClaimsApi {

    private final GetClaimUseCase getClaim;
    private final ClaimApiMapper mapper;
    private final CurrentActor currentActor;
    private final Clock clock;

    public ClaimsController(GetClaimUseCase getClaim, ClaimApiMapper mapper, CurrentActor currentActor, Clock clock) {
        this.getClaim = getClaim;
        this.mapper = mapper;
        this.currentActor = currentActor;
        this.clock = clock;
    }

    @Override
    public ResponseEntity<ClaimDetail> getClaim(UUID claimId) {
        Actor actor = currentActor.get();
        return ResponseEntity.ok(mapper.toDetail(getClaim.handle(actor, claimId),
                new ClaimViewContext(actor, clock.instant())));
    }

    @Override
    public ResponseEntity<InformationRequest> getInformationRequest(UUID claimId, UUID requestId) {
        return ResponseEntity.ok(mapper.toDto(getClaim.informationRequest(currentActor.get(), claimId, requestId)));
    }
}
