package com.claimflow.workload.application;

import java.time.Instant;
import java.util.UUID;

public record MyWorkloadView(UUID handlerId, Instant asOf, int slaDays, int totalOpen, int underReview,
                             int awaitingInformation, int approvedPendingSettlement, int days0To7, int days8To14,
                             int over14Days, int slaBreaches, int unassignedInMarket) {
}
