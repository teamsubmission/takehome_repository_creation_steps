package com.claimflow.claims.application.port;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface IdempotencyKeyStore {

    Optional<StoredSubmission> find(UUID claimantId, String key);

    void record(UUID claimantId, String key, String requestHash, UUID claimId, Instant at);

    record StoredSubmission(String requestHash, UUID claimId) {
    }
}
