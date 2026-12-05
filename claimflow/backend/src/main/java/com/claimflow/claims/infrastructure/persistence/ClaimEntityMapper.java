package com.claimflow.claims.infrastructure.persistence;

import com.claimflow.claims.domain.Claim;
import com.claimflow.claims.domain.ClaimNumber;
import com.claimflow.claims.domain.Decision;
import com.claimflow.claims.domain.InformationRequest;
import com.claimflow.claims.domain.ReserveMovement;
import com.claimflow.claims.domain.StatusChange;
import com.claimflow.shared.domain.Money;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.List;
import java.util.Optional;

/**
 * Hand-written on purpose (MapStruct is used at the API edge). Aggregate persistence is not a field
 * copy: history lists are append-only, information requests are upserted by id, and the root is
 * rebuilt through {@link Claim#fromSnapshot}. Explicit code makes those semantics reviewable.
 */
final class ClaimEntityMapper {

    private ClaimEntityMapper() {
    }

    static Claim toDomain(ClaimEntity e) {
        Currency currency = Currency.getInstance(e.getCurrency());
        Decision decision = e.getDecisionOutcome() == null ? null : new Decision(e.getDecisionOutcome(),
                money(e.getDecisionAmount(), currency), e.getDecisionReason(), e.getDecisionNotes(), e.getDecidedBy(),
                e.getDecidedAt());
        List<StatusChange> changes = e.getStatusChanges().stream()
                .map(c -> new StatusChange(c.getFromStatus(), c.getToStatus(), c.getActorId(), c.getReason(),
                        c.getOccurredAt()))
                .toList();
        List<InformationRequest> requests = e.getInformationRequests().stream()
                .map(r -> new InformationRequest(r.getId(), r.getQuestion(), r.getRequestedBy(), r.getRequestedAt(),
                        r.getResponse(), r.getRespondedAt(), r.getStatus()))
                .toList();
        List<ReserveMovement> movements = e.getReserveMovements().stream()
                .map(m -> new ReserveMovement(Money.of(m.getPreviousAmount(), currency),
                        Money.of(m.getNewAmount(), currency), m.getReason(), m.getActorId(), m.getOccurredAt()))
                .toList();
        return Claim.fromSnapshot(new Claim.Snapshot(e.getId(), new ClaimNumber(e.getClaimNumber()), e.getPolicyId(),
                e.getPolicyNumber(), e.getClaimantId(), e.getClaimantName(), e.getType(), e.getMarket(),
                e.getIncidentDate(), e.getReportedAt(), e.getDescription(), e.getLocation(),
                Money.of(e.getEstimatedLoss(), currency), Money.of(e.getMaximumPayable(), currency),
                e.getVersion() == null ? 0L : e.getVersion(), e.getStatus(), e.getAssignedHandlerId(),
                Money.of(e.getReserveAmount(), currency), money(e.getApprovedAmount(), currency), decision,
                e.getPaymentReference(), e.getUpdatedAt(), e.getEventSequence(), changes, requests, movements));
    }

    static void apply(Claim claim, ClaimEntity e) {
        if (e.isNew()) {
            e.initialise(claim.getClaimNumber().value(), claim.getPolicyId(), claim.getPolicyNumber(),
                    claim.getClaimantId(), claim.getClaimantName(), claim.getType(), claim.getMarket(),
                    claim.getReserve().currency().getCurrencyCode(), claim.getIncidentDate(), claim.getReportedAt(),
                    claim.getDescription(), claim.getLocation(), claim.getEstimatedLoss().amount(),
                    claim.getMaximumPayable().amount());
        }
        e.updateState(claim.getStatus(), claim.getAssignedHandlerId(), claim.getReserve().amount(),
                amount(claim.getApprovedAmount()), claim.getPaymentReference(), claim.getEventSequence(),
                claim.getUpdatedAt());
        Decision d = claim.getDecision();
        if (d != null) {
            e.updateDecision(d.outcome(), amount(d.amount()), d.reason(), d.notes(), d.decidedBy(), d.decidedAt());
        }

        List<StatusChange> changes = claim.getStatusChanges();
        for (int i = e.getStatusChanges().size(); i < changes.size(); i++) {
            StatusChange c = changes.get(i);
            e.addStatusChange(new StatusChangeEntity(c.from(), c.to(), c.actorId(), c.reason(), c.occurredAt()));
        }
        List<ReserveMovement> movements = claim.getReserveMovements();
        for (int i = e.getReserveMovements().size(); i < movements.size(); i++) {
            ReserveMovement m = movements.get(i);
            e.addReserveMovement(new ReserveMovementEntity(m.previous().amount(), m.current().amount(),
                    m.current().currency().getCurrencyCode(), m.reason(), m.actorId(), m.occurredAt()));
        }
        for (InformationRequest r : claim.getInformationRequests()) {
            InformationRequestEntity entity = findRequest(e, r).orElseGet(() -> {
                InformationRequestEntity created = new InformationRequestEntity(r.getId(), r.getQuestion(),
                        r.getRequestedBy(), r.getRequestedAt());
                e.addInformationRequest(created);
                return created;
            });
            entity.update(r.getResponse(), r.getRespondedAt(), r.getStatus());
        }
    }

    private static Optional<InformationRequestEntity> findRequest(ClaimEntity e, InformationRequest r) {
        return e.getInformationRequests().stream().filter(x -> x.getId().equals(r.getId())).findFirst();
    }

    private static Money money(BigDecimal amount, Currency currency) {
        return amount == null ? null : Money.of(amount, currency);
    }

    private static BigDecimal amount(Money money) {
        return money == null ? null : money.amount();
    }
}
