package com.claimflow.claims.application;

import com.claimflow.claims.application.port.ClaimQueryRepository;
import com.claimflow.claims.domain.ClaimStatus;
import com.claimflow.shared.application.InvalidRequestException;
import com.claimflow.shared.application.PageQuery;
import com.claimflow.shared.application.PageResult;
import com.claimflow.shared.domain.ActionForbiddenException;
import com.claimflow.shared.domain.Actor;
import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.ProductType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

/** Staff queue. Market scope comes from the token, never from the request. */
@Service
@Transactional(readOnly = true)
public class SearchClaimsUseCase {

    public static final Set<String> SORTABLE = Set.of("reportedAt", "incidentDate", "claimNumber", "status",
            "reserve", "updatedAt");

    private final ClaimQueryRepository queries;

    public SearchClaimsUseCase(ClaimQueryRepository queries) {
        this.queries = queries;
    }

    public record Filters(ClaimStatus status, ProductType type, Market market, String assignee,
                          LocalDate reportedFrom, LocalDate reportedTo, String text) {
    }

    public PageResult<ClaimSummaryView> handle(Actor actor, Filters filters, int page, int size, String sort) {
        if (!actor.isStaff()) {
            throw new ActionForbiddenException("ROLE_NOT_PERMITTED", "The claims queue is for claims staff");
        }
        Market market = effectiveMarket(actor, filters.market());
        PageQuery pageQuery = PageQuery.of(page, size, sort, "reportedAt");
        if (!SORTABLE.contains(pageQuery.sortField())) {
            throw new InvalidRequestException("sort", "Unsupported sort field " + pageQuery.sortField());
        }
        if (filters.reportedFrom() != null && filters.reportedTo() != null
                && filters.reportedFrom().isAfter(filters.reportedTo())) {
            throw new InvalidRequestException("reportedFrom", "reportedFrom must not be after reportedTo");
        }
        boolean unassignedOnly = "unassigned".equalsIgnoreCase(filters.assignee());
        UUID assigneeId = unassignedOnly ? null : assigneeId(actor, filters.assignee());
        String text = filters.text() == null || filters.text().isBlank() ? null : filters.text().strip();

        return queries.search(new ClaimSearchCriteria(market, filters.status(), filters.type(), assigneeId,
                unassignedOnly, null, filters.reportedFrom(), filters.reportedTo(), text), pageQuery);
    }

    private static Market effectiveMarket(Actor actor, Market requested) {
        if (actor.market() == null) {
            return requested;
        }
        if (requested != null && requested != actor.market()) {
            throw new ActionForbiddenException("OUT_OF_MARKET", "You can only view claims in market " + actor.market());
        }
        return actor.market();
    }

    private static UUID assigneeId(Actor actor, String assignee) {
        if (assignee == null || assignee.isBlank()) {
            return null;
        }
        if ("me".equalsIgnoreCase(assignee)) {
            return actor.id();
        }
        try {
            return UUID.fromString(assignee);
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException("assignee", "assignee must be 'me', 'unassigned' or a handler id");
        }
    }
}
