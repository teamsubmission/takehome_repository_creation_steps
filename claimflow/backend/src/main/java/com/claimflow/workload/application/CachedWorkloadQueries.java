package com.claimflow.workload.application;

import com.claimflow.shared.domain.Market;
import com.claimflow.workload.application.port.WorkloadReadModel;
import com.claimflow.workload.domain.Sla;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/**
 * Dashboard totals, cached in Redis.
 *
 * <p>{@code @Cacheable}: the first call for a key (e.g. market "SG") runs the SQL and stores the
 * result in Redis; later calls return the stored copy without touching Postgres. Entries are
 * dropped after 30 seconds, and also as soon as a new event changes the data
 * (see {@link ProjectClaimEventUseCase}). A regional manager's key is "APAC".
 *
 * <p><b>Common Spring trap, and why this is a separate class.</b> Spring implements
 * {@code @Cacheable} by wrapping the bean in a proxy. Only calls that come <i>from outside</i> go
 * through the proxy. If these methods lived in {@code GetExposureUseCase} and were called from
 * another method in that same class, the call would skip the proxy and the cache would silently
 * never be used.
 */
@Service
@Transactional(readOnly = true)
public class CachedWorkloadQueries {

    private final WorkloadReadModel readModel;
    private final Sla sla;
    private final Clock clock;

    public CachedWorkloadQueries(WorkloadReadModel readModel, Sla sla, Clock clock) {
        this.readModel = readModel;
        this.sla = sla;
        this.clock = clock;
    }

    @Cacheable(cacheNames = WorkloadCaches.TEAM_WORKLOAD, key = "#market == null ? 'APAC' : #market.name()")
    public TeamWorkloadView teamWorkload(Market market) {
        return readModel.teamWorkload(market, clock.instant(), sla);
    }

    @Cacheable(cacheNames = WorkloadCaches.EXPOSURE, key = "#market == null ? 'APAC' : #market.name()")
    public ExposureView exposure(Market market) {
        return readModel.exposure(market);
    }
}
