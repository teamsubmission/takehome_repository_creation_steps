package com.claimflow.workload.infrastructure;

import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.Money;
import com.claimflow.shared.domain.ProductType;
import com.claimflow.workload.application.port.ClaimProjectionRepository;
import com.claimflow.workload.domain.ClaimStage;
import com.claimflow.workload.domain.ProjectedClaim;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Currency;
import java.util.Optional;
import java.util.UUID;

/** Plain SQL: a flat read-model row gains nothing from an ORM. */
@Repository
class JdbcClaimProjectionRepository implements ClaimProjectionRepository {

    private final JdbcTemplate jdbc;

    JdbcClaimProjectionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<ProjectedClaim> find(UUID claimId) {
        return jdbc.query("select * from claim_projection where claim_id = ? for update", this::map, claimId)
                .stream().findFirst();
    }

    @Override
    public void save(ProjectedClaim c) {
        jdbc.update("""
                insert into claim_projection (claim_id, claim_number, market, type, stage, handler_id, reserve, currency,
                                              submitted_at, decided_at, closed_at, last_sequence, last_event_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                on conflict (claim_id) do update set
                    stage = excluded.stage, handler_id = excluded.handler_id, reserve = excluded.reserve,
                    decided_at = excluded.decided_at, closed_at = excluded.closed_at,
                    last_sequence = excluded.last_sequence, last_event_at = excluded.last_event_at
                """,
                c.getClaimId(), c.getClaimNumber(), c.getMarket().name(), c.getType().name(), c.getStage().name(),
                c.getHandlerId(), c.getReserve().amount(), c.getReserve().currency().getCurrencyCode(),
                ts(c.getSubmittedAt()), ts(c.getDecidedAt()), ts(c.getClosedAt()), c.getLastSequence(),
                ts(c.getLastEventAt()));
    }

    private ProjectedClaim map(ResultSet rs, int row) throws SQLException {
        return new ProjectedClaim(rs.getObject("claim_id", UUID.class), rs.getString("claim_number"),
                Market.valueOf(rs.getString("market")), ProductType.valueOf(rs.getString("type")),
                instant(rs, "submitted_at"), ClaimStage.valueOf(rs.getString("stage")),
                rs.getObject("handler_id", UUID.class),
                Money.of(rs.getBigDecimal("reserve"), Currency.getInstance(rs.getString("currency"))),
                instant(rs, "decided_at"), instant(rs, "closed_at"), rs.getLong("last_sequence"),
                instant(rs, "last_event_at"));
    }

    private static Timestamp ts(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp ts = rs.getTimestamp(column);
        return ts == null ? null : ts.toInstant();
    }
}
