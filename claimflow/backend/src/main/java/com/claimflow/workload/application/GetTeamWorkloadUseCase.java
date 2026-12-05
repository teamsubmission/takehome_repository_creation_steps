package com.claimflow.workload.application;

import com.claimflow.shared.domain.ActionForbiddenException;
import com.claimflow.shared.domain.Actor;
import com.claimflow.shared.domain.Role;
import org.springframework.stereotype.Service;

/** Manager's team view, scoped to their market (all markets for a regional manager). */
@Service
public class GetTeamWorkloadUseCase {

    private final CachedWorkloadQueries queries;

    public GetTeamWorkloadUseCase(CachedWorkloadQueries queries) {
        this.queries = queries;
    }

    public TeamWorkloadView handle(Actor actor) {
        if (!actor.is(Role.MANAGER)) {
            throw new ActionForbiddenException("ROLE_NOT_PERMITTED", "Team workload is for managers");
        }
        return queries.teamWorkload(actor.market());
    }
}
