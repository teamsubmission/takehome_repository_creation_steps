package com.claimflow.claims.application;

import com.claimflow.claims.application.port.ClaimQueryRepository;
import com.claimflow.shared.application.PageQuery;
import com.claimflow.shared.application.PageResult;
import com.claimflow.shared.domain.ActionForbiddenException;
import com.claimflow.shared.domain.Actor;
import com.claimflow.shared.domain.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ListMyClaimsUseCase {

    private final ClaimQueryRepository queries;

    public ListMyClaimsUseCase(ClaimQueryRepository queries) {
        this.queries = queries;
    }

    public PageResult<ClaimSummaryView> handle(Actor actor, int page, int size) {
        if (!actor.is(Role.CLAIMANT)) {
            throw new ActionForbiddenException("ROLE_NOT_PERMITTED", "Only claimants have their own claims");
        }
        return queries.search(ClaimSearchCriteria.forClaimant(actor.id()), PageQuery.of(page, size, null, "reportedAt"));
    }
}
