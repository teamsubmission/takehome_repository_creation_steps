package com.claimflow.workload.application;

import com.claimflow.shared.domain.ActionForbiddenException;
import com.claimflow.shared.domain.Actor;
import com.claimflow.shared.domain.Role;
import com.claimflow.workload.application.port.WorkloadReadModel;
import com.claimflow.workload.domain.Sla;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/** Not cached: per-handler, cheap (indexed on handler_id), and handlers expect it to reflect their last action. */
@Service
@Transactional(readOnly = true)
public class GetMyWorkloadUseCase {

    private final WorkloadReadModel readModel;
    private final Sla sla;
    private final Clock clock;

    public GetMyWorkloadUseCase(WorkloadReadModel readModel, Sla sla, Clock clock) {
        this.readModel = readModel;
        this.sla = sla;
        this.clock = clock;
    }

    public MyWorkloadView handle(Actor actor) {
        if (!actor.is(Role.HANDLER)) {
            throw new ActionForbiddenException("ROLE_NOT_PERMITTED", "Workload is for handlers");
        }
        return readModel.myWorkload(actor.id(), actor.market(), clock.instant(), sla);
    }
}
