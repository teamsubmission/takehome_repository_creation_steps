package com.claimflow.claims.application;

import com.claimflow.claims.application.port.ClaimRepository;
import com.claimflow.claims.application.port.IdempotencyKeyStore;
import com.claimflow.claims.domain.Claim;
import com.claimflow.claims.domain.ClaimNumber;
import com.claimflow.claims.domain.Cover;
import com.claimflow.claims.domain.IncidentReport;
import com.claimflow.policy.application.PolicyDirectory;
import com.claimflow.policy.domain.Policy;
import com.claimflow.shared.domain.ActionForbiddenException;
import com.claimflow.shared.domain.DomainRuleViolationException;
import com.claimflow.shared.domain.ResourceNotFoundException;
import com.claimflow.shared.domain.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Use case: a claimant reports a new claim ({@code POST /api/v1/claims}).
 *
 * <h2>What a "use case" class does</h2>
 * Controllers handle HTTP; the {@link Claim} class holds the rules. A use case sits between them
 * and directs the work: load what is needed, call the domain, save the result. It is also where
 * the database transaction starts ({@code @Transactional}): everything in {@link #handle} is saved
 * together or not at all.
 *
 * <h2>Idempotency: why the Idempotency-Key header?</h2>
 * Mobile networks drop responses. If the claimant's app retries "submit" we must not create two
 * claims. The client sends a unique key per submission; the first time we store
 * (claimant, key, fingerprint-of-body, claim id). On a retry with the same key and body we return
 * the original claim (response header {@code Idempotent-Replayed: true}). The same key with a
 * different body is a client bug, so we answer 422.
 */
@Service
public class SubmitClaimUseCase {

    private final ClaimRepository claims;
    private final IdempotencyKeyStore idempotencyKeys;
    private final PolicyDirectory policies;
    private final Clock clock;

    public SubmitClaimUseCase(ClaimRepository claims, IdempotencyKeyStore idempotencyKeys,
                              PolicyDirectory policies, Clock clock) {
        this.claims = claims;
        this.idempotencyKeys = idempotencyKeys;
        this.policies = policies;
        this.clock = clock;
    }

    public record Result(Claim claim, boolean replayed) {
    }

    @Transactional
    public Result handle(SubmitClaimCommand command) {
        // Step 1: only claimants can submit (SecurityConfig already checks the role; this is defence in depth).
        if (!command.actor().is(Role.CLAIMANT)) {
            throw new ActionForbiddenException("ROLE_NOT_PERMITTED", "Only claimants can report a claim");
        }
        UUID claimantId = command.actor().id();
        String fingerprint = command.fingerprint();

        // Step 2: have we seen this Idempotency-Key before? If so, this is a retry.
        var previous = idempotencyKeys.find(claimantId, command.idempotencyKey());
        if (previous.isPresent()) {
            if (!previous.get().requestHash().equals(fingerprint)) {
                throw new DomainRuleViolationException("IDEMPOTENCY_KEY_REUSED",
                        "Idempotency-Key was already used for a different request");
            }
            Claim original = claims.findById(previous.get().claimId())
                    .orElseThrow(() -> new ResourceNotFoundException("CLAIM_NOT_FOUND", "Original claim not found"));
            return new Result(original, true);
        }

        // Step 3: find the policy. It must belong to this claimant.
        // Unknown policy and someone else's policy look the same to the caller: don't confirm policy numbers exist.
        Policy policy = policies.findByPolicyNumber(command.policyNumber())
                .filter(p -> p.holderId().equals(claimantId))
                .orElseThrow(() -> new DomainRuleViolationException("POLICY_NOT_FOUND",
                        "No policy " + command.policyNumber() + " found for the current claimant"));

        // Step 4: give the claim a human-friendly number like CLM-SG-2026-000070 (per market, per year).
        Instant now = clock.instant();
        int year = LocalDate.ofInstant(now, policy.market().zone()).getYear();
        ClaimNumber number = claims.nextClaimNumber(policy.market(), year);
        // Step 5: let the domain apply all the business rules and build the claim (may throw 403/422).
        Claim claim = Claim.submit(UUID.randomUUID(), number, toCover(policy), command.actor(),
                new IncidentReport(command.type(), command.incidentDate(), command.description(), command.location(),
                        command.estimatedLoss()),
                now);

        // Step 6: save the claim AND its "ClaimSubmitted" event (outbox) AND the idempotency key,
        // all in this one transaction. If anything fails, nothing is saved.
        Claim saved = claims.save(claim);
        idempotencyKeys.record(claimantId, command.idempotencyKey(), fingerprint, saved.getId(), now);
        return new Result(saved, false);
    }

    /** Copies the policy facts the claims rules need into a claims-module value (modules don't share entities). */
    static Cover toCover(Policy p) {
        return new Cover(p.id(), p.policyNumber(), p.holderId(), p.holderName(), p.product(), p.market(),
                p.sumInsured(), p.excess(), p.effectiveFrom(), p.expiresOn(), p.isActive());
    }
}
