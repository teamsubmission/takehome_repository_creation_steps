package com.claimflow.claims.infrastructure.persistence;

import com.claimflow.claims.application.port.IdempotencyKeyStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Two concurrent first submissions with the same key both miss {@link #find}; the primary key makes
 * the second insert fail and its transaction roll back (409), so no duplicate claim is ever committed.
 */
@Repository
class JdbcIdempotencyKeyStore implements IdempotencyKeyStore {

    private final JdbcTemplate jdbc;

    JdbcIdempotencyKeyStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<StoredSubmission> find(UUID claimantId, String key) {
        return jdbc.query("""
                        select request_hash, claim_id from idempotency_key
                        where claimant_id = ? and idempotency_key = ?
                        """,
                (rs, i) -> new StoredSubmission(rs.getString(1), rs.getObject(2, UUID.class)), claimantId, key)
                .stream().findFirst();
    }

    @Override
    public void record(UUID claimantId, String key, String requestHash, UUID claimId, Instant at) {
        jdbc.update("""
                insert into idempotency_key (claimant_id, idempotency_key, request_hash, claim_id, created_at)
                values (?, ?, ?, ?, ?)
                """, claimantId, key, requestHash, claimId, Timestamp.from(at));
    }
}
