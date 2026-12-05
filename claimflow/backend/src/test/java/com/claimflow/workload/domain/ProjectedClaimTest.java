package com.claimflow.workload.domain;

import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.Money;
import com.claimflow.shared.domain.ProductType;
import com.claimflow.shared.events.ClaimEvent;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProjectedClaimTest {

    static final UUID CLAIM = UUID.randomUUID();
    static final UUID CLAIMANT = UUID.randomUUID();
    static final UUID HANDLER = UUID.randomUUID();
    static final Instant T0 = Instant.parse("2026-11-01T00:00:00Z");
    static final String NUMBER = "CLM-HK-2026-000001";

    static ClaimEvent.ClaimSubmitted submitted() {
        return new ClaimEvent.ClaimSubmitted(CLAIM, NUMBER, CLAIMANT, 1, T0, UUID.randomUUID(), ProductType.PROPERTY,
                Market.HK, LocalDate.parse("2026-10-30"), Money.of("50000", "HKD"));
    }

    static Instant t(int day) {
        return T0.plusSeconds(day * 86_400L);
    }

    @Test
    void foldsTheHappyPath() {
        ProjectedClaim p = ProjectedClaim.start(submitted());
        assertThat(p.getStage()).isEqualTo(ClaimStage.SUBMITTED);
        assertThat(p.getReserve()).isEqualTo(Money.of("50000", "HKD"));

        assertThat(p.apply(new ClaimEvent.ClaimAssigned(CLAIM, NUMBER, CLAIMANT, 2, t(1), HANDLER))).isTrue();
        assertThat(p.getHandlerId()).isEqualTo(HANDLER);
        assertThat(p.getStage()).isEqualTo(ClaimStage.UNDER_REVIEW);

        p.apply(new ClaimEvent.InformationRequested(CLAIM, NUMBER, CLAIMANT, 3, t(2), UUID.randomUUID(), "q"));
        assertThat(p.getStage()).isEqualTo(ClaimStage.AWAITING_INFORMATION);
        p.apply(new ClaimEvent.InformationProvided(CLAIM, NUMBER, CLAIMANT, 4, t(3), UUID.randomUUID()));
        assertThat(p.getStage()).isEqualTo(ClaimStage.UNDER_REVIEW);
        p.apply(new ClaimEvent.ReserveChanged(CLAIM, NUMBER, CLAIMANT, 5, t(4), Money.of("50000", "HKD"),
                Money.of("42000", "HKD"), "quote"));
        assertThat(p.getReserve()).isEqualTo(Money.of("42000", "HKD"));
        p.apply(new ClaimEvent.ClaimApproved(CLAIM, NUMBER, CLAIMANT, 6, t(5), Money.of("40000", "HKD")));
        assertThat(p.getStage()).isEqualTo(ClaimStage.APPROVED);
        assertThat(p.getStage().isOpen()).isTrue();
        assertThat(p.getDecidedAt()).isEqualTo(t(5));
        assertThat(p.getReserve()).isEqualTo(Money.of("40000", "HKD"));
        p.apply(new ClaimEvent.ClaimSettled(CLAIM, NUMBER, CLAIMANT, 7, t(6), Money.of("40000", "HKD")));
        assertThat(p.getStage()).isEqualTo(ClaimStage.SETTLED);
        assertThat(p.getStage().isOpen()).isFalse();
        assertThat(p.getReserve().isZero()).isTrue();
        assertThat(p.getClosedAt()).isEqualTo(t(6));
        assertThat(p.getLastSequence()).isEqualTo(7);
        assertThat(p.getLastEventAt()).isEqualTo(t(6));
    }

    @Test
    void rejectionAndWithdrawalCloseWithZeroReserve() {
        ProjectedClaim rejected = ProjectedClaim.start(submitted());
        rejected.apply(new ClaimEvent.ClaimAssigned(CLAIM, NUMBER, CLAIMANT, 2, t(1), HANDLER));
        rejected.apply(new ClaimEvent.ClaimRejected(CLAIM, NUMBER, CLAIMANT, 3, t(2), "OTHER"));
        assertThat(rejected.getStage()).isEqualTo(ClaimStage.REJECTED);
        assertThat(rejected.getReserve().isZero()).isTrue();
        assertThat(rejected.getDecidedAt()).isEqualTo(t(2));

        ProjectedClaim withdrawn = ProjectedClaim.start(submitted());
        withdrawn.apply(new ClaimEvent.ClaimWithdrawn(CLAIM, NUMBER, CLAIMANT, 2, t(1)));
        assertThat(withdrawn.getStage()).isEqualTo(ClaimStage.WITHDRAWN);
        assertThat(withdrawn.getClosedAt()).isEqualTo(t(1));
    }

    @Test
    void staleAndReplayedEventsAreIgnored() {
        ProjectedClaim p = ProjectedClaim.start(submitted());
        p.apply(new ClaimEvent.ClaimAssigned(CLAIM, NUMBER, CLAIMANT, 2, t(1), HANDLER));

        assertThat(p.apply(submitted())).isFalse();
        assertThat(p.apply(new ClaimEvent.ClaimAssigned(CLAIM, NUMBER, CLAIMANT, 2, t(1), UUID.randomUUID()))).isFalse();
        assertThat(p.getHandlerId()).isEqualTo(HANDLER);
        assertThat(p.getStage()).isEqualTo(ClaimStage.UNDER_REVIEW);
    }

    @Test
    void stagesKnowWhetherTheSlaClockRuns() {
        assertThat(ClaimStage.AWAITING_INFORMATION.isAwaitingDecision()).isTrue();
        assertThat(ClaimStage.APPROVED.isAwaitingDecision()).isFalse();
    }

    @Test
    void slaThresholdIsDaysBeforeNow() {
        assertThat(new Sla(14).breachThreshold(t(14))).isEqualTo(T0);
        assertThatThrownBy(() -> new Sla(0)).isInstanceOf(IllegalArgumentException.class);
    }
}
