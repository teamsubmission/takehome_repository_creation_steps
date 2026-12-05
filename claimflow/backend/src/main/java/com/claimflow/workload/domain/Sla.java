package com.claimflow.workload.domain;

import java.time.Duration;
import java.time.Instant;

/** Decision SLA: a claim should be decided within {@code days} calendar days of being reported. */
public record Sla(int days) {

    public Sla {
        if (days < 1) {
            throw new IllegalArgumentException("SLA must be at least one day");
        }
    }

    /** Claims reported at or before this instant and still undecided are in breach. */
    public Instant breachThreshold(Instant now) {
        return now.minus(Duration.ofDays(days));
    }
}
