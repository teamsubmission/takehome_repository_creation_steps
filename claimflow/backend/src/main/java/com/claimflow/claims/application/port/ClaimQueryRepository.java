package com.claimflow.claims.application.port;

import com.claimflow.claims.application.ClaimSearchCriteria;
import com.claimflow.claims.application.ClaimSummaryView;
import com.claimflow.shared.application.PageQuery;
import com.claimflow.shared.application.PageResult;

/** Read side for lists: returns flat summaries, never whole aggregates (no N+1, no over-fetching). */
public interface ClaimQueryRepository {

    PageResult<ClaimSummaryView> search(ClaimSearchCriteria criteria, PageQuery page);
}
