package com.claimflow.workload.infrastructure;

import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.Money;
import com.claimflow.workload.application.ExposureView;
import com.claimflow.workload.application.MyWorkloadView;
import com.claimflow.workload.application.TeamWorkloadView;
import com.claimflow.workload.application.port.WorkloadReadModel;
import com.claimflow.workload.domain.Sla;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** GROUP BY queries over claim_projection (never over the claims module's tables). */
@Repository
class JdbcWorkloadReadModel implements WorkloadReadModel {

    private static final String OPEN = "('SUBMITTED','UNDER_REVIEW','AWAITING_INFORMATION','APPROVED')";
    private static final String HANDLER_OPEN = "('UNDER_REVIEW','AWAITING_INFORMATION','APPROVED')";
    private static final String AWAITING_DECISION = "('SUBMITTED','UNDER_REVIEW','AWAITING_INFORMATION')";

    private final JdbcTemplate jdbc;

    JdbcWorkloadReadModel(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public MyWorkloadView myWorkload(UUID handlerId, Market market, Instant now, Sla sla) {
        Timestamp sevenDaysAgo = Timestamp.from(now.minus(Duration.ofDays(7)));
        Timestamp fourteenDaysAgo = Timestamp.from(now.minus(Duration.ofDays(14)));
        Timestamp breach = Timestamp.from(sla.breachThreshold(now));
        int[] counts = jdbc.queryForObject("""
                        select count(*) filter (where stage in %1$s),
                               count(*) filter (where stage = 'UNDER_REVIEW'),
                               count(*) filter (where stage = 'AWAITING_INFORMATION'),
                               count(*) filter (where stage = 'APPROVED'),
                               count(*) filter (where stage in %1$s and submitted_at > ?),
                               count(*) filter (where stage in %1$s and submitted_at <= ? and submitted_at > ?),
                               count(*) filter (where stage in %1$s and submitted_at <= ?),
                               count(*) filter (where stage in %2$s and submitted_at <= ?)
                        from claim_projection where handler_id = ?
                        """.formatted(HANDLER_OPEN, AWAITING_DECISION),
                (rs, i) -> new int[]{rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5),
                        rs.getInt(6), rs.getInt(7), rs.getInt(8)},
                sevenDaysAgo, sevenDaysAgo, fourteenDaysAgo, fourteenDaysAgo, breach, handlerId);
        Integer unassigned = jdbc.queryForObject(
                "select count(*) from claim_projection where stage = 'SUBMITTED' and market = ?",
                Integer.class, market.name());
        return new MyWorkloadView(handlerId, asOf(market, now), sla.days(), counts[0], counts[1], counts[2], counts[3],
                counts[4], counts[5], counts[6], counts[7], unassigned == null ? 0 : unassigned);
    }

    @Override
    public TeamWorkloadView teamWorkload(Market market, Instant now, Sla sla) {
        Timestamp windowStart = Timestamp.from(now.minus(Duration.ofDays(30)));
        Timestamp breach = Timestamp.from(sla.breachThreshold(now));
        List<Object> args = new ArrayList<>(List.of(windowStart, windowStart, breach));
        String scope = "";
        if (market != null) {
            scope = " and s.market = ?";
            args.add(market.name());
        }
        List<TeamWorkloadView.HandlerWorkload> handlers = jdbc.query("""
                        select s.id, s.name, s.market,
                               count(p.claim_id) filter (where p.stage in %1$s) as open,
                               count(p.claim_id) filter (where p.stage = 'AWAITING_INFORMATION') as awaiting,
                               count(p.claim_id) filter (where p.decided_at >= ?) as decided,
                               avg(extract(epoch from (p.decided_at - p.submitted_at)) / 86400.0)
                                   filter (where p.decided_at >= ?) as avg_days,
                               count(p.claim_id) filter (where p.stage in %2$s and p.submitted_at <= ?) as breaches
                        from staff_member s
                        left join claim_projection p on p.handler_id = s.id
                        where s.role = 'HANDLER'%3$s
                        group by s.id, s.name, s.market
                        order by s.market, s.name
                        """.formatted(HANDLER_OPEN, AWAITING_DECISION, scope),
                (rs, i) -> {
                    BigDecimal avg = rs.getBigDecimal("avg_days");
                    return new TeamWorkloadView.HandlerWorkload(rs.getObject("id", UUID.class), rs.getString("name"),
                            rs.getString("market"), rs.getInt("open"), rs.getInt("awaiting"), rs.getInt("decided"),
                            avg == null ? null : avg.setScale(1, java.math.RoundingMode.HALF_UP).doubleValue(),
                            rs.getInt("breaches"));
                },
                args.toArray());
        Integer unassigned = market == null
                ? jdbc.queryForObject("select count(*) from claim_projection where stage = 'SUBMITTED'", Integer.class)
                : jdbc.queryForObject("select count(*) from claim_projection where stage = 'SUBMITTED' and market = ?",
                        Integer.class, market.name());
        return new TeamWorkloadView(scope(market), asOf(market, now), sla.days(), unassigned == null ? 0 : unassigned,
                handlers);
    }

    @Override
    public ExposureView exposure(Market market) {
        String sql = "select currency, market, type, sum(reserve) as outstanding, count(*) as claims "
                + "from claim_projection where stage in " + OPEN
                + (market == null ? "" : " and market = ?")
                + " group by currency, market, type order by currency, market, type";
        Object[] args = market == null ? new Object[0] : new Object[]{market.name()};
        Map<String, List<ExposureView.Line>> byCurrency = new LinkedHashMap<>();
        jdbc.query(sql, rs -> {
            byCurrency.computeIfAbsent(rs.getString("currency"), k -> new ArrayList<>())
                    .add(new ExposureView.Line(rs.getString("market"), rs.getString("type"),
                            inCurrencyUnits(rs.getBigDecimal("outstanding"), rs.getString("currency")),
                            rs.getInt("claims")));
        }, args);
        List<ExposureView.CurrencyExposure> currencies = byCurrency.entrySet().stream()
                .map(e -> new ExposureView.CurrencyExposure(e.getKey(),
                        e.getValue().stream().map(ExposureView.Line::outstanding).reduce(BigDecimal.ZERO, BigDecimal::add),
                        e.getValue().stream().mapToInt(ExposureView.Line::openClaims).sum(),
                        List.copyOf(e.getValue())))
                .toList();
        return new ExposureView(scope(market), asOf(market, null), currencies);
    }

    /** SUM() over numeric(19,4) comes back with 4 decimals; show it in the currency's own (SGD 2, IDR 0). */
    private static BigDecimal inCurrencyUnits(BigDecimal amount, String currency) {
        return Money.of(amount, java.util.Currency.getInstance(currency)).amount();
    }

    /** Freshness of the read model: the time of the latest event it reflects. */
    private Instant asOf(Market market, Instant fallback) {
        Timestamp latest = market == null
                ? jdbc.queryForObject("select max(last_event_at) from claim_projection", Timestamp.class)
                : jdbc.queryForObject("select max(last_event_at) from claim_projection where market = ?",
                        Timestamp.class, market.name());
        return latest == null ? (fallback == null ? Instant.EPOCH : fallback) : latest.toInstant();
    }

    private static String scope(Market market) {
        return market == null ? "APAC" : market.name();
    }
}
