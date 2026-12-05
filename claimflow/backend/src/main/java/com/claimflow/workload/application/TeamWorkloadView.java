package com.claimflow.workload.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record TeamWorkloadView(String scope, Instant asOf, int slaDays, int unassigned,
                               List<HandlerWorkload> handlers) {

    /** {@code averageDaysToDecision} is null when the handler made no decisions in the window. */
    public record HandlerWorkload(UUID handlerId, String name, String market, int open, int awaitingInformation,
                                  int decidedLast30Days, Double averageDaysToDecision, int slaBreaches) {
    }
}
