package com.claimflow.workload.application;

import com.claimflow.shared.events.ClaimEvent;
import com.claimflow.workload.application.port.ClaimProjectionRepository;
import com.claimflow.workload.domain.ProjectedClaim;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Optional;

/**
 * Updates the dashboard copy of one claim when an event arrives.
 *
 * <h2>What is a "projection" / read model?</h2>
 * Manager dashboards ask questions like "total open reserves per currency" or "claims per handler
 * past their deadline". Computing those from the full claim tables on every page view would be slow.
 * So we keep a separate, flat table, {@code claim_projection}, with one row per claim holding just
 * what dashboards need. Each event updates that row ("folds" the event into it). The price is that
 * dashboards can be a fraction of a second behind ("eventually consistent"), which is why the
 * API returns an {@code asOf} time.
 *
 * <h2>The cache</h2>
 * Dashboard totals are also cached in Redis ({@link CachedWorkloadQueries}). After the projection
 * changes we clear those caches, but only <i>after the transaction commits</i>. If we cleared
 * them before, a dashboard request in between could read the old data and put it straight back
 * into the cache.
 */
@Service
public class ProjectClaimEventUseCase {

    private final ClaimProjectionRepository projections;
    private final CacheManager caches;

    public ProjectClaimEventUseCase(ClaimProjectionRepository projections, CacheManager caches) {
        this.projections = projections;
        this.caches = caches;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void handle(ClaimEvent event) {
        Optional<ProjectedClaim> existing = projections.find(event.claimId());
        ProjectedClaim projected;
        if (existing.isPresent()) {
            projected = existing.get();
            // apply() returns false if this event's sequence number is not newer than the last one applied.
            if (!projected.apply(event)) {
                return;
            }
        } else if (event instanceof ClaimEvent.ClaimSubmitted submitted) {
            projected = ProjectedClaim.start(submitted);
        } else {
            // Per-claim ordering on one partition makes this impossible in normal operation; fail loudly → DLT.
            throw new IllegalStateException("No projection for claim " + event.claimId()
                    + " when applying " + event.eventType() + " #" + event.sequence());
        }
        projections.save(projected);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                clear(WorkloadCaches.EXPOSURE);
                clear(WorkloadCaches.TEAM_WORKLOAD);
            }
        });
    }

    private void clear(String name) {
        Cache cache = caches.getCache(name);
        if (cache != null) {
            cache.clear();
        }
    }
}
