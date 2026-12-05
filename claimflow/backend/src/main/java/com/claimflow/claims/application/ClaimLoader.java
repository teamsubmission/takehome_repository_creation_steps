package com.claimflow.claims.application;

import com.claimflow.claims.application.port.ClaimRepository;
import com.claimflow.claims.domain.Claim;
import com.claimflow.shared.domain.Actor;
import com.claimflow.shared.domain.ResourceNotFoundException;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Loads a claim only if the current user may see it. Claimants see their own claims; staff see
 * claims in their market.
 *
 * <p>Security detail: a claim you may not see gets the same 404 as a claim that does not exist,
 * not a 403. A 403 would confirm "yes, this id exists", which leaks information.
 */
@Component
public class ClaimLoader {

    private final ClaimRepository claims;

    public ClaimLoader(ClaimRepository claims) {
        this.claims = claims;
    }

    public Claim loadVisible(UUID claimId, Actor actor) {
        return claims.findById(claimId)
                .filter(claim -> claim.isVisibleTo(actor))
                .orElseThrow(() -> new ResourceNotFoundException("CLAIM_NOT_FOUND", "Claim " + claimId + " not found"));
    }
}
