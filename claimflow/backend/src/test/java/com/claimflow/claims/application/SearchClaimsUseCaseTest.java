package com.claimflow.claims.application;

import com.claimflow.claims.application.port.ClaimQueryRepository;
import com.claimflow.claims.domain.ClaimStatus;
import com.claimflow.shared.application.InvalidRequestException;
import com.claimflow.shared.application.PageQuery;
import com.claimflow.shared.application.PageResult;
import com.claimflow.shared.domain.ActionForbiddenException;
import com.claimflow.shared.domain.Market;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static com.claimflow.claims.domain.ClaimFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SearchClaimsUseCaseTest {

    @Mock
    ClaimQueryRepository queries;

    SearchClaimsUseCase useCase;
    ArgumentCaptor<ClaimSearchCriteria> criteria = ArgumentCaptor.forClass(ClaimSearchCriteria.class);
    ArgumentCaptor<PageQuery> page = ArgumentCaptor.forClass(PageQuery.class);

    @BeforeEach
    void setUp() {
        useCase = new SearchClaimsUseCase(queries);
    }

    private static SearchClaimsUseCase.Filters filters(Market market, String assignee, String text) {
        return new SearchClaimsUseCase.Filters(ClaimStatus.SUBMITTED, null, market, assignee, null, null, text);
    }

    private void stubEmpty() {
        when(queries.search(any(), any())).thenReturn(new PageResult<>(List.of(), 0, 20, 0, 0));
    }

    @Test
    void marketScopeComesFromTheTokenNotTheRequest() {
        stubEmpty();
        useCase.handle(handler(), filters(null, null, "  "), 0, 20, null);

        verify(queries).search(criteria.capture(), page.capture());
        assertThat(criteria.getValue().market()).isEqualTo(Market.SG);
        assertThat(criteria.getValue().status()).isEqualTo(ClaimStatus.SUBMITTED);
        assertThat(criteria.getValue().text()).isNull();
        assertThat(page.getValue().sortField()).isEqualTo("reportedAt");
        assertThat(page.getValue().ascending()).isFalse();
    }

    @Test
    void askingForAnotherMarketIsForbidden() {
        assertThatThrownBy(() -> useCase.handle(handler(), filters(Market.HK, null, null), 0, 20, null))
                .isInstanceOf(ActionForbiddenException.class);
    }

    @Test
    void regionalManagerMayFilterAnyMarket() {
        stubEmpty();
        useCase.handle(regionalManager(), filters(Market.ID, null, null), 0, 20, "claimNumber,asc");
        verify(queries).search(criteria.capture(), page.capture());
        assertThat(criteria.getValue().market()).isEqualTo(Market.ID);
        assertThat(page.getValue().ascending()).isTrue();
    }

    @Test
    void assigneeAcceptsMeUnassignedOrAnId() {
        stubEmpty();
        UUID someone = UUID.randomUUID();
        useCase.handle(handler(), filters(null, "me", " CLM "), 0, 20, null);
        useCase.handle(handler(), filters(null, "unassigned", null), 0, 20, null);
        useCase.handle(handler(), filters(null, someone.toString(), null), 0, 20, null);

        verify(queries, org.mockito.Mockito.times(3)).search(criteria.capture(), any());
        List<ClaimSearchCriteria> calls = criteria.getAllValues();
        assertThat(calls.get(0).assigneeId()).isEqualTo(HANDLER_ID);
        assertThat(calls.get(0).text()).isEqualTo("CLM");
        assertThat(calls.get(1).unassignedOnly()).isTrue();
        assertThat(calls.get(1).assigneeId()).isNull();
        assertThat(calls.get(2).assigneeId()).isEqualTo(someone);
    }

    @Test
    void rejectsBadAssigneeSortAndDateRange() {
        assertThatThrownBy(() -> useCase.handle(handler(), filters(null, "bob", null), 0, 20, null))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> useCase.handle(handler(), filters(null, null, null), 0, 20, "description"))
                .isInstanceOf(InvalidRequestException.class);
        SearchClaimsUseCase.Filters backwards = new SearchClaimsUseCase.Filters(null, null, null, null,
                LocalDate.parse("2026-12-01"), LocalDate.parse("2026-11-01"), null);
        assertThatThrownBy(() -> useCase.handle(handler(), backwards, 0, 20, null))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> useCase.handle(handler(), filters(null, null, null), 0, 500, null))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void claimantsCannotUseTheQueue() {
        assertThatThrownBy(() -> useCase.handle(claimant(), filters(null, null, null), 0, 20, null))
                .isInstanceOf(ActionForbiddenException.class);
    }

    @Test
    void myClaimsAreScopedToTheClaimant() {
        stubEmpty();
        new ListMyClaimsUseCase(queries).handle(claimant(), 1, 10);
        verify(queries).search(criteria.capture(), page.capture());
        assertThat(criteria.getValue().claimantId()).isEqualTo(CLAIMANT_ID);
        assertThat(page.getValue().page()).isEqualTo(1);
        assertThatThrownBy(() -> new ListMyClaimsUseCase(queries).handle(handler(), 0, 10))
                .isInstanceOf(ActionForbiddenException.class);
    }
}
