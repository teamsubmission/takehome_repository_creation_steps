package com.claimflow.claims.application;

import com.claimflow.claims.domain.Claim;
import com.claimflow.claims.domain.InformationRequest;
import com.claimflow.shared.domain.Actor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Claim detail. Deliberately read from the write model (not a projection, not cached): the caller
 * must see their own change immediately, and it is a primary-key lookup.
 */
@Service
@Transactional(readOnly = true)
public class GetClaimUseCase {

    private final ClaimLoader loader;

    public GetClaimUseCase(ClaimLoader loader) {
        this.loader = loader;
    }

    public Claim handle(Actor actor, UUID claimId) {
        return loader.loadVisible(claimId, actor);
    }

    public InformationRequest informationRequest(Actor actor, UUID claimId, UUID requestId) {
        return loader.loadVisible(claimId, actor).informationRequest(requestId);
    }
}
