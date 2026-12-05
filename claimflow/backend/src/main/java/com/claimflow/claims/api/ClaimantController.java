package com.claimflow.claims.api;

import com.claimflow.claims.application.ListMyClaimsUseCase;
import com.claimflow.claims.application.ProvideInformationUseCase;
import com.claimflow.claims.application.SubmitClaimCommand;
import com.claimflow.claims.application.SubmitClaimUseCase;
import com.claimflow.claims.application.WithdrawClaimUseCase;
import com.claimflow.contract.api.ClaimantApi;
import com.claimflow.contract.model.ClaimDetail;
import com.claimflow.contract.model.ClaimSummaryPage;
import com.claimflow.contract.model.InformationResponseRequest;
import com.claimflow.contract.model.SubmitClaimRequest;
import com.claimflow.contract.model.WithdrawRequest;
import com.claimflow.shared.domain.Actor;
import com.claimflow.shared.domain.ProductType;
import com.claimflow.shared.security.CurrentActor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.time.Clock;
import java.util.UUID;

/**
 * HTTP endpoints used by claimants (policyholders).
 *
 * <h2>How a request reaches this class</h2>
 * <ol>
 *   <li>The URLs, parameters and JSON shapes are NOT declared here. They come from
 *       {@code contract/openapi.yaml}. At build time the OpenAPI generator turns that file into the
 *       Java interface {@link ClaimantApi} (with {@code @PostMapping} etc.) and the request/response
 *       classes ({@code SubmitClaimRequest}, {@code ClaimDetail}, …). We just implement the interface,
 *       so the code can never drift from the published contract.</li>
 *   <li>Before we're called, Spring Security has already checked the JWT and the role
 *       (see {@code SecurityConfig}) and Bean Validation has checked the body (400 if invalid).</li>
 *   <li>Each method then does the same four things: who is calling ({@link CurrentActor}) →
 *       call the use case → convert the result to the API shape ({@link ClaimApiMapper}) → return.</li>
 * </ol>
 * There is deliberately no business logic in controllers. Errors thrown deeper down become
 * JSON "problem details" in {@code ApiExceptionHandler}.
 */
@RestController
public class ClaimantController implements ClaimantApi {

    static final String REPLAYED_HEADER = "Idempotent-Replayed";

    private final SubmitClaimUseCase submit;
    private final ListMyClaimsUseCase listMine;
    private final ProvideInformationUseCase provideInformation;
    private final WithdrawClaimUseCase withdraw;
    private final ClaimApiMapper mapper;
    private final CurrentActor currentActor;
    private final Clock clock;

    public ClaimantController(SubmitClaimUseCase submit, ListMyClaimsUseCase listMine,
                              ProvideInformationUseCase provideInformation, WithdrawClaimUseCase withdraw,
                              ClaimApiMapper mapper, CurrentActor currentActor, Clock clock) {
        this.submit = submit;
        this.listMine = listMine;
        this.provideInformation = provideInformation;
        this.withdraw = withdraw;
        this.mapper = mapper;
        this.currentActor = currentActor;
        this.clock = clock;
    }

    /** POST /api/v1/claims: report a new claim. Returns 201 Created with the full claim. */
    @Override
    public ResponseEntity<ClaimDetail> submitClaim(String idempotencyKey, SubmitClaimRequest body) {
        Actor actor = currentActor.get();   // who is calling, taken from the validated JWT
        // Convert API types (generated from the contract) into domain types, then run the use case.
        SubmitClaimUseCase.Result result = submit.handle(new SubmitClaimCommand(actor, idempotencyKey,
                body.getPolicyNumber(), ProductType.valueOf(body.getType().name()), body.getIncidentDate(),
                body.getDescription(), body.getLocation(), body.getEstimatedLoss()));
        UUID id = result.claim().getId();
        return ResponseEntity.created(URI.create("/api/v1/claims/" + id))
                .header(REPLAYED_HEADER, String.valueOf(result.replayed()))
                .body(mapper.toDetail(result.claim(), context(actor)));
    }

    @Override
    public ResponseEntity<ClaimSummaryPage> listMyClaims(Integer page, Integer size) {
        Actor actor = currentActor.get();
        return ResponseEntity.ok(mapper.toPage(listMine.handle(actor, page, size), context(actor)));
    }

    @Override
    public ResponseEntity<ClaimDetail> respondToInformationRequest(UUID claimId, UUID requestId,
                                                                   InformationResponseRequest body) {
        Actor actor = currentActor.get();
        return ResponseEntity.ok(mapper.toDetail(
                provideInformation.handle(actor, claimId, requestId, body.getResponse()), context(actor)));
    }

    @Override
    public ResponseEntity<ClaimDetail> withdrawClaim(UUID claimId, WithdrawRequest body) {
        Actor actor = currentActor.get();
        return ResponseEntity.ok(mapper.toDetail(withdraw.handle(actor, claimId, body.getReason()), context(actor)));
    }

    private ClaimViewContext context(Actor actor) {
        return new ClaimViewContext(actor, clock.instant());
    }
}
