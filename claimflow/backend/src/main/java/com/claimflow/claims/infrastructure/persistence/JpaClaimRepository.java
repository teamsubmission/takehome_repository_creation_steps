package com.claimflow.claims.infrastructure.persistence;

import com.claimflow.claims.application.port.ClaimRepository;
import com.claimflow.claims.domain.Claim;
import com.claimflow.claims.domain.ClaimNumber;
import com.claimflow.shared.domain.Market;
import com.claimflow.shared.messaging.OutboxWriter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Saves and loads {@link Claim}s using JPA/Hibernate (PostgreSQL).
 *
 * <p>The use cases only know the {@link ClaimRepository} interface (a "port"). This class is the
 * "adapter" that implements it with a real database. Because of that split, the domain and
 * application code never import JPA, and the unit tests can use an in-memory fake instead.
 *
 * <p>We keep two separate classes: the domain {@code Claim} (rules) and the JPA {@code ClaimEntity}
 * (table mapping). {@link ClaimEntityMapper} copies between them. That costs some boilerplate, but
 * database annotations stay out of the business rules.
 */
@Repository
class JpaClaimRepository implements ClaimRepository {

    private final ClaimJpaRepository jpa;
    private final JdbcTemplate jdbc;
    private final OutboxWriter outbox;

    JpaClaimRepository(ClaimJpaRepository jpa, JdbcTemplate jdbc, OutboxWriter outbox) {
        this.jpa = jpa;
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Override
    public Optional<Claim> findById(UUID id) {
        return jpa.findById(id).map(ClaimEntityMapper::toDomain);
    }

    /**
     * Saves the claim and its new events, inside the caller's transaction (started by the use case).
     *
     * <p><b>Optimistic locking, i.e. how we stop two people overwriting each other.</b> The
     * {@code claim} table has a {@code version} column. Hibernate's UPDATE says
     * {@code ... WHERE id = ? AND version = <version we loaded>} and bumps the version. If someone
     * else saved in the meantime, the version no longer matches, zero rows update, and Hibernate
     * throws {@code OptimisticLockingFailureException}. {@code ApiExceptionHandler} turns that into
     * a 409 "reload and try again". No database locks are held while the user is thinking.
     *
     * <p><b>Transactional outbox.</b> The events go into the {@code outbox_event} table in the SAME
     * transaction as the claim. So either both are saved or neither is. We never end up with "claim
     * approved but no event sent" or "event sent but approval rolled back". {@code OutboxRelay}
     * publishes them to Kafka afterwards.
     */
    @Override
    public Claim save(Claim claim) {
        // 1. Copy the domain object onto the JPA entity (new claim, or the one Hibernate already tracks).
        ClaimEntity entity = jpa.findById(claim.getId()).orElseGet(() -> ClaimEntity.newClaim(claim.getId()));
        ClaimEntityMapper.apply(claim, entity);
        // 2. Write it now (flush) so a version conflict surfaces here, before we write any events.
        ClaimEntity saved = jpa.saveAndFlush(entity);
        // 3. Same transaction: append the events the domain raised (e.g. ClaimApproved) to the outbox.
        outbox.append(claim.pullPendingEvents());
        return ClaimEntityMapper.toDomain(saved);
    }

    /**
     * Next number in the per-market, per-year counter, as ONE atomic SQL statement ("upsert"): insert 1
     * for a new (market, year), otherwise add 1 and return the new value. Two simultaneous submits
     * can never get the same number, because Postgres serialises the row update.
     */
    @Override
    public ClaimNumber nextClaimNumber(Market market, int year) {
        Long next = jdbc.queryForObject("""
                insert into claim_number_sequence (market, year, last_value) values (?, ?, 1)
                on conflict (market, year) do update set last_value = claim_number_sequence.last_value + 1
                returning last_value
                """, Long.class, market.name(), year);
        return ClaimNumber.of(market, year, next == null ? 1 : next);
    }

    @Override
    public long count() {
        return jpa.count();
    }
}
