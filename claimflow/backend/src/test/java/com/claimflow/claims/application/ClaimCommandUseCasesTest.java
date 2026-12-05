package com.claimflow.claims.application;

import com.claimflow.claims.application.port.ClaimRepository;
import com.claimflow.claims.domain.Claim;
import com.claimflow.claims.domain.ClaimFixtures;
import com.claimflow.claims.domain.ClaimStatus;
import com.claimflow.claims.domain.DecisionOutcome;
import com.claimflow.claims.domain.RejectionReason;
import com.claimflow.shared.domain.DomainException;
import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.ResourceNotFoundException;
import com.claimflow.shared.events.ClaimEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static com.claimflow.claims.domain.ClaimFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Every command use case: load visible claim → domain behaviour → save (which emits to the outbox). */
@ExtendWith(MockitoExtension.class)
class ClaimCommandUseCasesTest {

    @Mock
    ClaimRepository claims;

    ClaimLoader loader;
    Clock clock;

    @BeforeEach
    void setUp() {
        loader = new ClaimLoader(claims);
        clock = Clock.fixed(NOW, ZoneOffset.UTC);
    }

    private Claim stored(Claim claim) {
        when(claims.findById(claim.getId())).thenReturn(Optional.of(claim));
        when(claims.save(claim)).thenReturn(claim);
        claim.pullPendingEvents();
        return claim;
    }

    @Test
    void pickUp() {
        Claim claim = stored(submitted());
        Claim result = new PickUpClaimUseCase(loader, claims, clock).handle(handler(), claim.getId());
        assertThat(result.getStatus()).isEqualTo(ClaimStatus.UNDER_REVIEW);
        assertThat(result.getAssignedHandlerId()).isEqualTo(HANDLER_ID);
        assertThat(result.pullPendingEvents()).singleElement().isInstanceOf(ClaimEvent.ClaimAssigned.class);
    }

    @Test
    void requestAndProvideInformation() {
        Claim claim = stored(underReview());
        RequestInformationUseCase.Result requested = new RequestInformationUseCase(loader, claims, clock)
                .handle(handler(), claim.getId(), "Police report?");
        assertThat(requested.request().getQuestion()).isEqualTo("Police report?");
        assertThat(claim.getStatus()).isEqualTo(ClaimStatus.AWAITING_INFORMATION);

        Claim answered = new ProvideInformationUseCase(loader, claims, clock)
                .handle(claimant(), claim.getId(), requested.request().getId(), "PR-1");
        assertThat(answered.getStatus()).isEqualTo(ClaimStatus.UNDER_REVIEW);
    }

    @Test
    void changeReserve() {
        Claim claim = stored(underReview());
        Claim result = new ChangeReserveUseCase(loader, claims, clock)
                .handle(handler(), claim.getId(), new BigDecimal("7000"), "Quote");
        assertThat(result.getReserve()).isEqualTo(sgd("7000"));
    }

    @Test
    void approveThenSettle() {
        Claim claim = stored(underReview());
        new DecideClaimUseCase(loader, claims, clock).handle(handler(), claim.getId(),
                new DecideClaimCommand(DecisionOutcome.APPROVED, new BigDecimal("4000"), null, "ok"));
        assertThat(claim.getStatus()).isEqualTo(ClaimStatus.APPROVED);

        Claim settled = new SettleClaimUseCase(loader, claims, clock).handle(handler(), claim.getId(), "PAY-1");
        assertThat(settled.getStatus()).isEqualTo(ClaimStatus.SETTLED);
    }

    @Test
    void reject() {
        Claim claim = stored(underReview());
        Claim result = new DecideClaimUseCase(loader, claims, clock).handle(handler(), claim.getId(),
                new DecideClaimCommand(DecisionOutcome.REJECTED, null, RejectionReason.NOT_COVERED, null));
        assertThat(result.getStatus()).isEqualTo(ClaimStatus.REJECTED);
    }

    @Test
    void withdraw() {
        Claim claim = stored(submitted());
        Claim result = new WithdrawClaimUseCase(loader, claims, clock).handle(claimant(), claim.getId(), "Sorted");
        assertThat(result.getStatus()).isEqualTo(ClaimStatus.WITHDRAWN);
    }

    @Test
    void invisibleClaimIsNotFoundAndNothingIsSaved() {
        Claim claim = ClaimFixtures.submitted();
        when(claims.findById(claim.getId())).thenReturn(Optional.of(claim));

        assertThatThrownBy(() -> new PickUpClaimUseCase(loader, claims, clock)
                .handle(handlerIn(Market.TH), claim.getId()))
                .isInstanceOf(ResourceNotFoundException.class)
                .extracting(e -> ((DomainException) e).code()).isEqualTo("CLAIM_NOT_FOUND");
        assertThatThrownBy(() -> new WithdrawClaimUseCase(loader, claims, clock)
                .handle(otherClaimant(), claim.getId(), null))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(claims, never()).save(any());
    }

    @Test
    void missingClaimIsNotFound() {
        UUID id = UUID.randomUUID();
        when(claims.findById(id)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> new GetClaimUseCase(loader).handle(claimant(), id))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void getClaimAndInformationRequest() {
        Claim claim = awaitingInformation();
        when(claims.findById(claim.getId())).thenReturn(Optional.of(claim));
        GetClaimUseCase get = new GetClaimUseCase(loader);

        assertThat(get.handle(manager(), claim.getId())).isSameAs(claim);
        assertThat(get.informationRequest(claimant(), claim.getId(), REQUEST_ID).getQuestion())
                .isEqualTo("Please send photos");
    }
}
