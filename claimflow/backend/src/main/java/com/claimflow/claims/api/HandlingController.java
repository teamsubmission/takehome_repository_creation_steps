package com.claimflow.claims.api;

import com.claimflow.claims.application.ChangeReserveUseCase;
import com.claimflow.claims.application.DecideClaimCommand;
import com.claimflow.claims.application.DecideClaimUseCase;
import com.claimflow.claims.application.PickUpClaimUseCase;
import com.claimflow.claims.application.RequestInformationUseCase;
import com.claimflow.claims.application.SearchClaimsUseCase;
import com.claimflow.claims.application.SettleClaimUseCase;
import com.claimflow.claims.domain.DecisionOutcome;
import com.claimflow.claims.domain.RejectionReason;
import com.claimflow.contract.api.HandlingApi;
import com.claimflow.contract.model.ClaimDetail;
import com.claimflow.contract.model.ClaimStatus;
import com.claimflow.contract.model.ClaimSummaryPage;
import com.claimflow.contract.model.ClaimType;
import com.claimflow.contract.model.DecisionRequest;
import com.claimflow.contract.model.InformationRequest;
import com.claimflow.contract.model.Market;
import com.claimflow.contract.model.RequestInformationRequest;
import com.claimflow.contract.model.ReserveChangeRequest;
import com.claimflow.contract.model.SettlementRequest;
import com.claimflow.shared.domain.Actor;
import com.claimflow.shared.domain.ProductType;
import com.claimflow.shared.security.CurrentActor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;

/**
 * HTTP endpoints used by claims handlers: search the queue, pick up, ask for information, change
 * the reserve, decide and settle.
 *
 * <p>Same pattern as {@link ClaimantController}: implements the interface generated from
 * {@code contract/openapi.yaml}, and every method is "who is calling → use case → map to DTO".
 * Most responses return the updated {@link ClaimDetail} (including the new {@code allowedActions}),
 * so the UI can redraw right away without a second request.
 */
@RestController
public class HandlingController implements HandlingApi {

    private final SearchClaimsUseCase search;
    private final PickUpClaimUseCase pickUp;
    private final RequestInformationUseCase requestInformation;
    private final ChangeReserveUseCase changeReserve;
    private final DecideClaimUseCase decide;
    private final SettleClaimUseCase settle;
    private final ClaimApiMapper mapper;
    private final CurrentActor currentActor;
    private final Clock clock;

    public HandlingController(SearchClaimsUseCase search, PickUpClaimUseCase pickUp,
                              RequestInformationUseCase requestInformation, ChangeReserveUseCase changeReserve,
                              DecideClaimUseCase decide, SettleClaimUseCase settle, ClaimApiMapper mapper,
                              CurrentActor currentActor, Clock clock) {
        this.search = search;
        this.pickUp = pickUp;
        this.requestInformation = requestInformation;
        this.changeReserve = changeReserve;
        this.decide = decide;
        this.settle = settle;
        this.mapper = mapper;
        this.currentActor = currentActor;
        this.clock = clock;
    }

    /** GET /api/v1/claims?status=&amp;assignee=me|unassigned&amp;q=…: the handler/manager queue, paged. */
    @Override
    public ResponseEntity<ClaimSummaryPage> searchClaims(ClaimStatus status, ClaimType type, Market market,
                                                         String assignee, LocalDate reportedFrom, LocalDate reportedTo,
                                                         String q, Integer page, Integer size, String sort) {
        Actor actor = currentActor.get();
        SearchClaimsUseCase.Filters filters = new SearchClaimsUseCase.Filters(
                status == null ? null : com.claimflow.claims.domain.ClaimStatus.valueOf(status.name()),
                type == null ? null : ProductType.valueOf(type.name()),
                market == null ? null : com.claimflow.shared.domain.Market.valueOf(market.name()),
                assignee, reportedFrom, reportedTo, q);
        return ResponseEntity.ok(mapper.toPage(search.handle(actor, filters, page, size, sort), context(actor)));
    }

    /** POST /api/v1/claims/{id}/assignment: "Pick up". 409 if someone else got there first. */
    @Override
    public ResponseEntity<ClaimDetail> pickUpClaim(UUID claimId) {
        Actor actor = currentActor.get();
        return ResponseEntity.ok(mapper.toDetail(pickUp.handle(actor, claimId), context(actor)));
    }

    @Override
    public ResponseEntity<InformationRequest> requestInformation(UUID claimId, RequestInformationRequest body) {
        RequestInformationUseCase.Result result = requestInformation.handle(currentActor.get(), claimId, body.getQuestion());
        URI location = URI.create("/api/v1/claims/" + claimId + "/information-requests/" + result.request().getId());
        return ResponseEntity.created(location).body(mapper.toDto(result.request()));
    }

    @Override
    public ResponseEntity<ClaimDetail> changeReserve(UUID claimId, ReserveChangeRequest body) {
        Actor actor = currentActor.get();
        return ResponseEntity.ok(mapper.toDetail(
                changeReserve.handle(actor, claimId, body.getAmount(), body.getReason()), context(actor)));
    }

    /** POST /api/v1/claims/{id}/decision: approve (with amount) or reject (with reason code). */
    @Override
    public ResponseEntity<ClaimDetail> decideClaim(UUID claimId, DecisionRequest body) {
        Actor actor = currentActor.get();
        DecideClaimCommand command = new DecideClaimCommand(DecisionOutcome.valueOf(body.getOutcome().name()),
                body.getAmount(), body.getReasonCode() == null ? null : RejectionReason.valueOf(body.getReasonCode().name()),
                body.getNotes());
        return ResponseEntity.ok(mapper.toDetail(decide.handle(actor, claimId, command), context(actor)));
    }

    @Override
    public ResponseEntity<ClaimDetail> settleClaim(UUID claimId, SettlementRequest body) {
        Actor actor = currentActor.get();
        return ResponseEntity.ok(mapper.toDetail(settle.handle(actor, claimId, body.getPaymentReference()), context(actor)));
    }

    private ClaimViewContext context(Actor actor) {
        return new ClaimViewContext(actor, clock.instant());
    }
}
