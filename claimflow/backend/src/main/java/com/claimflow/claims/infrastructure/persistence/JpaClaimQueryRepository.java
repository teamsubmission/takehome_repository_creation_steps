package com.claimflow.claims.infrastructure.persistence;

import com.claimflow.claims.application.ClaimSearchCriteria;
import com.claimflow.claims.application.ClaimSummaryView;
import com.claimflow.claims.application.port.ClaimQueryRepository;
import com.claimflow.shared.application.PageQuery;
import com.claimflow.shared.application.PageResult;
import com.claimflow.shared.domain.Money;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;

import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Queue/list reads: one paged query on the claim table, scalar columns only (no child collections touched). */
@Repository
class JpaClaimQueryRepository implements ClaimQueryRepository {

    /** API sort names → entity attributes. Anything else was already rejected upstream. */
    private static final Map<String, String> SORT_COLUMNS = Map.of(
            "reportedAt", "reportedAt", "incidentDate", "incidentDate", "claimNumber", "claimNumber",
            "status", "status", "reserve", "reserveAmount", "updatedAt", "updatedAt");

    private final ClaimJpaRepository jpa;

    JpaClaimQueryRepository(ClaimJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public PageResult<ClaimSummaryView> search(ClaimSearchCriteria criteria, PageQuery query) {
        String column = SORT_COLUMNS.getOrDefault(query.sortField(), "reportedAt");
        Sort sort = Sort.by(query.ascending() ? Sort.Direction.ASC : Sort.Direction.DESC, column).and(Sort.by("id"));
        Page<ClaimEntity> page = jpa.findAll(matching(criteria), PageRequest.of(query.page(), query.size(), sort));
        return new PageResult<>(page.getContent().stream().map(JpaClaimQueryRepository::toView).toList(),
                page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    static Specification<ClaimEntity> matching(ClaimSearchCriteria c) {
        return (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            if (c.market() != null) {
                where.add(cb.equal(root.get("market"), c.market()));
            }
            if (c.status() != null) {
                where.add(cb.equal(root.get("status"), c.status()));
            }
            if (c.type() != null) {
                where.add(cb.equal(root.get("type"), c.type()));
            }
            if (c.unassignedOnly()) {
                where.add(cb.isNull(root.get("assignedHandlerId")));
            } else if (c.assigneeId() != null) {
                where.add(cb.equal(root.get("assignedHandlerId"), c.assigneeId()));
            }
            if (c.claimantId() != null) {
                where.add(cb.equal(root.get("claimantId"), c.claimantId()));
            }
            if (c.reportedFrom() != null) {
                where.add(cb.greaterThanOrEqualTo(root.get("reportedAt"),
                        c.reportedFrom().atStartOfDay().toInstant(ZoneOffset.UTC)));
            }
            if (c.reportedTo() != null) {
                where.add(cb.lessThan(root.get("reportedAt"),
                        c.reportedTo().plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC)));
            }
            if (c.text() != null) {
                String like = "%" + escapeLike(c.text().toLowerCase(Locale.ROOT)) + "%";
                where.add(cb.or(
                        cb.like(cb.lower(root.get("claimNumber")), like, '\\'),
                        cb.like(cb.lower(root.get("policyNumber")), like, '\\'),
                        cb.like(cb.lower(root.get("claimantName")), like, '\\')));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }

    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static ClaimSummaryView toView(ClaimEntity e) {
        return new ClaimSummaryView(e.getId(), e.getClaimNumber(), e.getPolicyNumber(), e.getClaimantName(),
                e.getType(), e.getMarket(), e.getStatus(), e.getIncidentDate(), e.getReportedAt(),
                e.getAssignedHandlerId(), Money.of(e.getReserveAmount(), Currency.getInstance(e.getCurrency())));
    }
}
