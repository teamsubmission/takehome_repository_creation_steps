package com.claimflow.claims.domain;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import static com.claimflow.claims.domain.ClaimStatus.*;
import static org.assertj.core.api.Assertions.assertThat;

class ClaimStatusTest {

    private static final Map<ClaimStatus, Set<ClaimStatus>> EXPECTED = Map.of(
            SUBMITTED, EnumSet.of(UNDER_REVIEW, WITHDRAWN),
            UNDER_REVIEW, EnumSet.of(AWAITING_INFORMATION, APPROVED, REJECTED),
            AWAITING_INFORMATION, EnumSet.of(UNDER_REVIEW),
            APPROVED, EnumSet.of(SETTLED),
            REJECTED, EnumSet.noneOf(ClaimStatus.class),
            SETTLED, EnumSet.noneOf(ClaimStatus.class),
            WITHDRAWN, EnumSet.noneOf(ClaimStatus.class));

    @Test
    void everyPairOfStatesMatchesTheLifecycleDiagram() {
        for (ClaimStatus from : values()) {
            for (ClaimStatus to : values()) {
                assertThat(from.canTransitionTo(to))
                        .as("%s -> %s", from, to)
                        .isEqualTo(EXPECTED.get(from).contains(to));
            }
        }
    }

    @Test
    void openStatusesCarryExposureAndTerminalOnesDoNot() {
        assertThat(EnumSet.allOf(ClaimStatus.class)).filteredOn(ClaimStatus::isOpen)
                .containsExactlyInAnyOrder(SUBMITTED, UNDER_REVIEW, AWAITING_INFORMATION, APPROVED);
        assertThat(EnumSet.allOf(ClaimStatus.class)).filteredOn(ClaimStatus::isTerminal)
                .containsExactlyInAnyOrder(REJECTED, SETTLED, WITHDRAWN);
    }
}
