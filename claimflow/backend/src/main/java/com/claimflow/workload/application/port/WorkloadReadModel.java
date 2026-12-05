package com.claimflow.workload.application.port;

import com.claimflow.shared.domain.Market;
import com.claimflow.workload.application.ExposureView;
import com.claimflow.workload.application.MyWorkloadView;
import com.claimflow.workload.application.TeamWorkloadView;
import com.claimflow.workload.domain.Sla;

import java.time.Instant;
import java.util.UUID;

/** Aggregate queries over the projection. {@code market == null} means all markets. */
public interface WorkloadReadModel {

    MyWorkloadView myWorkload(UUID handlerId, Market market, Instant now, Sla sla);

    TeamWorkloadView teamWorkload(Market market, Instant now, Sla sla);

    ExposureView exposure(Market market);
}
