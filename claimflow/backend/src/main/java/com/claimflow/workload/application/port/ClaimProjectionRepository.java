package com.claimflow.workload.application.port;

import com.claimflow.workload.domain.ProjectedClaim;

import java.util.Optional;
import java.util.UUID;

public interface ClaimProjectionRepository {

    Optional<ProjectedClaim> find(UUID claimId);

    void save(ProjectedClaim claim);
}
