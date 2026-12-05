package com.claimflow.workload.application;

import com.claimflow.shared.domain.ActionForbiddenException;
import com.claimflow.shared.domain.Actor;
import com.claimflow.shared.domain.Role;
import org.springframework.stereotype.Service;

/** Outstanding liability exposure for the manager's scope. */
@Service
public class GetExposureUseCase {

    private final CachedWorkloadQueries queries;

    public GetExposureUseCase(CachedWorkloadQueries queries) {
        this.queries = queries;
    }

    public ExposureView handle(Actor actor) {
        if (!actor.is(Role.MANAGER)) {
            throw new ActionForbiddenException("ROLE_NOT_PERMITTED", "Exposure is for managers");
        }
        return queries.exposure(actor.market());
    }
}
