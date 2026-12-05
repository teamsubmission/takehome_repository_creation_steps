package com.claimflow.workload.application;

import com.claimflow.shared.domain.ActionForbiddenException;
import com.claimflow.shared.domain.Actor;
import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.Money;
import com.claimflow.shared.domain.ProductType;
import com.claimflow.shared.domain.Role;
import com.claimflow.shared.events.ClaimEvent;
import com.claimflow.workload.application.port.ClaimProjectionRepository;
import com.claimflow.workload.application.port.WorkloadReadModel;
import com.claimflow.workload.domain.ClaimStage;
import com.claimflow.workload.domain.ProjectedClaim;
import com.claimflow.workload.domain.Sla;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkloadUseCasesTest {

    static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");
    static final UUID CLAIM = UUID.randomUUID();

    ClaimProjectionRepository projections = mock(ClaimProjectionRepository.class);
    WorkloadReadModel readModel = mock(WorkloadReadModel.class);
    CacheManager caches = new ConcurrentMapCacheManager(WorkloadCaches.EXPOSURE, WorkloadCaches.TEAM_WORKLOAD);
    Sla sla = new Sla(14);
    Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    @BeforeEach
    void startTransactionSynchronization() {
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void clearTransactionSynchronization() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    private static ClaimEvent.ClaimSubmitted submitted() {
        return new ClaimEvent.ClaimSubmitted(CLAIM, "CLM-SG-2026-000001", UUID.randomUUID(), 1, NOW, UUID.randomUUID(),
                ProductType.MOTOR, Market.SG, LocalDate.parse("2026-11-30"), Money.of("100", "SGD"));
    }

    private static void commit() {
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
    }

    @Test
    void firstEventCreatesProjectionAndEvictsCachesOnlyAfterCommit() {
        caches.getCache(WorkloadCaches.EXPOSURE).put("SG", "stale");
        when(projections.find(CLAIM)).thenReturn(Optional.empty());

        new ProjectClaimEventUseCase(projections, caches).handle(submitted());

        verify(projections).save(any(ProjectedClaim.class));
        assertThat(caches.getCache(WorkloadCaches.EXPOSURE).get("SG")).isNotNull();
        commit();
        assertThat(caches.getCache(WorkloadCaches.EXPOSURE).get("SG")).isNull();
    }

    @Test
    void appliesLaterEventsAndSkipsStaleOnes() {
        ProjectedClaim existing = ProjectedClaim.start(submitted());
        when(projections.find(CLAIM)).thenReturn(Optional.of(existing));
        ProjectClaimEventUseCase useCase = new ProjectClaimEventUseCase(projections, caches);

        useCase.handle(submitted());
        verify(projections, never()).save(any());

        useCase.handle(new ClaimEvent.ClaimAssigned(CLAIM, "CLM-SG-2026-000001", UUID.randomUUID(), 2, NOW,
                UUID.randomUUID()));
        verify(projections).save(existing);
        assertThat(existing.getStage()).isEqualTo(ClaimStage.UNDER_REVIEW);
    }

    @Test
    void eventForUnknownClaimFailsSoItIsRetriedThenDeadLettered() {
        when(projections.find(CLAIM)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> new ProjectClaimEventUseCase(projections, caches).handle(
                new ClaimEvent.ClaimWithdrawn(CLAIM, "CLM-SG-2026-000001", UUID.randomUUID(), 2, NOW)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void readUseCasesEnforceRolesAndScope() {
        Actor handler = new Actor(UUID.randomUUID(), Role.HANDLER, Market.SG);
        Actor manager = new Actor(UUID.randomUUID(), Role.MANAGER, Market.SG);
        Actor regional = new Actor(UUID.randomUUID(), Role.MANAGER, null);
        MyWorkloadView mine = new MyWorkloadView(handler.id(), NOW, 14, 1, 1, 0, 0, 1, 0, 0, 0, 3);
        TeamWorkloadView team = new TeamWorkloadView("APAC", NOW, 14, 0, List.of());
        ExposureView exposure = new ExposureView("SG", NOW, List.of());
        when(readModel.myWorkload(handler.id(), Market.SG, NOW, sla)).thenReturn(mine);
        when(readModel.teamWorkload(null, NOW, sla)).thenReturn(team);
        when(readModel.exposure(Market.SG)).thenReturn(exposure);
        CachedWorkloadQueries cached = new CachedWorkloadQueries(readModel, sla, clock);

        assertThat(new GetMyWorkloadUseCase(readModel, sla, clock).handle(handler)).isEqualTo(mine);
        assertThat(new GetTeamWorkloadUseCase(cached).handle(regional)).isEqualTo(team);
        assertThat(new GetExposureUseCase(cached).handle(manager)).isEqualTo(exposure);

        assertThatThrownBy(() -> new GetMyWorkloadUseCase(readModel, sla, clock).handle(manager))
                .isInstanceOf(ActionForbiddenException.class);
        assertThatThrownBy(() -> new GetTeamWorkloadUseCase(cached).handle(handler))
                .isInstanceOf(ActionForbiddenException.class);
        assertThatThrownBy(() -> new GetExposureUseCase(cached).handle(handler))
                .isInstanceOf(ActionForbiddenException.class);
    }
}
