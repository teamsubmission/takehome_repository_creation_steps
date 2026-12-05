package com.claimflow.claims.domain;

import com.claimflow.shared.domain.ActionForbiddenException;
import com.claimflow.shared.domain.Actor;
import com.claimflow.shared.domain.DomainConflictException;
import com.claimflow.shared.domain.DomainException;
import com.claimflow.shared.domain.DomainRuleViolationException;
import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.ProductType;
import com.claimflow.shared.domain.ResourceNotFoundException;
import com.claimflow.shared.events.ClaimEvent;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static com.claimflow.claims.domain.ClaimFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClaimTest {

    private static void assertFails(ThrowingCallable call, Class<? extends DomainException> type, String code) {
        assertThatThrownBy(call).isInstanceOf(type).extracting(e -> ((DomainException) e).code()).isEqualTo(code);
    }

    private static Claim submitWith(Cover cover, Actor actor, IncidentReport report) {
        return Claim.submit(UUID.randomUUID(), ClaimNumber.of(Market.SG, 2026, 1), cover, actor, report, NOW);
    }

    @Nested
    class FirstNoticeOfLoss {

        @Test
        void createsSubmittedClaimWithFormulaReserveAuditTrailAndEvent() {
            Claim claim = submitted();

            assertThat(claim.getStatus()).isEqualTo(ClaimStatus.SUBMITTED);
            assertThat(claim.getReserve()).isEqualTo(sgd("4500"));
            assertThat(claim.getMaximumPayable()).isEqualTo(sgd("79400"));
            assertThat(claim.getClaimantName()).isEqualTo("Tan Wei Ming");
            assertThat(claim.getStatusChanges()).singleElement()
                    .satisfies(c -> {
                        assertThat(c.from()).isNull();
                        assertThat(c.to()).isEqualTo(ClaimStatus.SUBMITTED);
                        assertThat(c.actorId()).isEqualTo(CLAIMANT_ID);
                    });
            assertThat(claim.getReserveMovements()).singleElement()
                    .satisfies(m -> {
                        assertThat(m.previous()).isEqualTo(sgd("0"));
                        assertThat(m.current()).isEqualTo(sgd("4500"));
                        assertThat(m.actorId()).isEqualTo(Actor.SYSTEM_ID);
                    });
            assertThat(claim.pullPendingEvents()).singleElement()
                    .isInstanceOfSatisfying(ClaimEvent.ClaimSubmitted.class, e -> {
                        assertThat(e.sequence()).isEqualTo(1);
                        assertThat(e.reserve()).isEqualTo(sgd("4500"));
                        assertThat(e.market()).isEqualTo(Market.SG);
                        assertThat(e.claimNumber()).isEqualTo("CLM-SG-2026-000123");
                    });
        }

        @Test
        void capsInitialReserveAtSumInsuredLessExcess() {
            Claim claim = submitWith(cover(), claimant(), report("250000"));

            assertThat(claim.getEstimatedLoss()).isEqualTo(sgd("250000"));
            assertThat(claim.getReserve()).isEqualTo(sgd("79400"));
        }

        @Test
        void onlyClaimantsCanReport() {
            assertFails(() -> submitWith(cover(), handler(), report("100")),
                    ActionForbiddenException.class, "ROLE_NOT_PERMITTED");
        }

        @Test
        void onlyThePolicyholderCanReport() {
            assertFails(() -> submitWith(cover(), otherClaimant(), report("100")),
                    DomainRuleViolationException.class, "NOT_POLICY_HOLDER");
        }

        @Test
        void rejectsClaimTypeThatDoesNotMatchProduct() {
            IncidentReport property = new IncidentReport(ProductType.PROPERTY, LocalDate.parse("2026-11-28"),
                    "Burst pipe", "Tampines", new BigDecimal("100"));
            assertFails(() -> submitWith(cover(), claimant(), property),
                    DomainRuleViolationException.class, "PRODUCT_MISMATCH");
        }

        @ParameterizedTest(name = "incident {0}, active={1}")
        @CsvSource({"2025-12-31, true", "2027-01-01, true", "2026-06-01, false"})
        void rejectsIncidentOutsideCoverOrOnInactivePolicy(String incidentDate, boolean active) {
            Cover cover = cover();
            Cover adjusted = new Cover(cover.policyId(), cover.policyNumber(), cover.holderId(), cover.holderName(),
                    cover.product(), cover.market(), cover.sumInsured(), cover.excess(), cover.effectiveFrom(),
                    LocalDate.parse("2027-12-31"), active);
            Cover chosen = incidentDate.startsWith("2027") ? cover : adjusted;
            IncidentReport report = new IncidentReport(ProductType.MOTOR, LocalDate.parse(incidentDate), "Dent",
                    "Orchard", new BigDecimal("100"));
            ThrowingCallable call = incidentDate.startsWith("2027")
                    ? () -> Claim.submit(UUID.randomUUID(), ClaimNumber.of(Market.SG, 2027, 1), chosen, claimant(),
                    report, java.time.Instant.parse("2027-01-02T00:00:00Z"))
                    : () -> submitWith(chosen, claimant(), report);
            assertFails(call, DomainRuleViolationException.class, "POLICY_NOT_ACTIVE");
        }

        @Test
        void incidentCannotBeInTheFutureInTheMarketsTimeZone() {
            // 02:00Z on 1 Dec is already 1 Dec in Singapore; 2 Dec is in the future.
            IncidentReport tomorrow = new IncidentReport(ProductType.MOTOR, LocalDate.parse("2026-12-02"), "Dent",
                    "Orchard", new BigDecimal("100"));
            assertFails(() -> submitWith(cover(), claimant(), tomorrow),
                    DomainRuleViolationException.class, "INCIDENT_IN_FUTURE");

            IncidentReport today = new IncidentReport(ProductType.MOTOR, LocalDate.parse("2026-12-01"), "Dent",
                    "Orchard", new BigDecimal("100"));
            assertThat(submitWith(cover(), claimant(), today).getStatus()).isEqualTo(ClaimStatus.SUBMITTED);
        }

        @Test
        void estimatedLossMustBePositive() {
            assertFails(() -> submitWith(cover(), claimant(), report("0")),
                    DomainRuleViolationException.class, "ESTIMATED_LOSS_INVALID");
        }

        @Test
        void descriptionIsRequired() {
            IncidentReport blank = new IncidentReport(ProductType.MOTOR, LocalDate.parse("2026-11-28"), "  ",
                    "Orchard", new BigDecimal("100"));
            assertFails(() -> submitWith(cover(), claimant(), blank),
                    DomainRuleViolationException.class, "FIELD_REQUIRED");
        }
    }

    @Nested
    class PickUp {

        @Test
        void assignsHandlerAndMovesToUnderReview() {
            Claim claim = submitted();
            claim.pullPendingEvents();

            claim.pickUp(handler(), NOW);

            assertThat(claim.getStatus()).isEqualTo(ClaimStatus.UNDER_REVIEW);
            assertThat(claim.getAssignedHandlerId()).isEqualTo(HANDLER_ID);
            assertThat(claim.pullPendingEvents()).singleElement()
                    .isInstanceOfSatisfying(ClaimEvent.ClaimAssigned.class, e -> {
                        assertThat(e.handlerId()).isEqualTo(HANDLER_ID);
                        assertThat(e.sequence()).isEqualTo(2);
                    });
        }

        @Test
        void claimantCannotPickUp() {
            assertFails(() -> submitted().pickUp(claimant(), NOW), ActionForbiddenException.class, "ROLE_NOT_PERMITTED");
        }

        @Test
        void handlerFromAnotherMarketCannotPickUp() {
            assertFails(() -> submitted().pickUp(handlerIn(Market.HK), NOW), ActionForbiddenException.class,
                    "OUT_OF_MARKET");
        }

        @Test
        void secondPickUpIsAnIllegalTransition() {
            Claim claim = underReview();
            assertFails(() -> claim.pickUp(otherHandler(), NOW), DomainConflictException.class,
                    "CLAIM_ILLEGAL_TRANSITION");
        }
    }

    @Nested
    class InformationRequests {

        @Test
        void requestMovesToAwaitingInformation() {
            Claim claim = underReview();
            claim.pullPendingEvents();

            InformationRequest request = claim.requestInformation(handler(), REQUEST_ID, "Photos please", NOW);

            assertThat(claim.getStatus()).isEqualTo(ClaimStatus.AWAITING_INFORMATION);
            assertThat(request.isOpen()).isTrue();
            assertThat(claim.getInformationRequests()).containsExactly(request);
            assertThat(claim.pullPendingEvents()).singleElement()
                    .isInstanceOfSatisfying(ClaimEvent.InformationRequested.class,
                            e -> assertThat(e.question()).isEqualTo("Photos please"));
        }

        @Test
        void onlyTheAssignedHandlerCanRequest() {
            assertFails(() -> underReview().requestInformation(otherHandler(), REQUEST_ID, "Photos", NOW),
                    ActionForbiddenException.class, "NOT_ASSIGNED_HANDLER");
        }

        @Test
        void cannotRequestWhileAlreadyAwaiting() {
            assertFails(() -> awaitingInformation().requestInformation(handler(), UUID.randomUUID(), "More", NOW),
                    DomainConflictException.class, "CLAIM_ILLEGAL_TRANSITION");
        }

        @Test
        void claimantAnswerReturnsClaimToReview() {
            Claim claim = awaitingInformation();
            claim.pullPendingEvents();

            claim.provideInformation(claimant(), REQUEST_ID, "Sent by email", NOW.plusSeconds(600));

            assertThat(claim.getStatus()).isEqualTo(ClaimStatus.UNDER_REVIEW);
            InformationRequest answered = claim.informationRequest(REQUEST_ID);
            assertThat(answered.getStatus()).isEqualTo(InformationRequest.Status.ANSWERED);
            assertThat(answered.getResponse()).isEqualTo("Sent by email");
            assertThat(claim.pullPendingEvents()).singleElement().isInstanceOf(ClaimEvent.InformationProvided.class);
        }

        @Test
        void onlyTheOwningClaimantCanAnswer() {
            assertFails(() -> awaitingInformation().provideInformation(otherClaimant(), REQUEST_ID, "x", NOW),
                    ActionForbiddenException.class, "NOT_CLAIM_OWNER");
        }

        @Test
        void unknownRequestIsNotFound() {
            assertFails(() -> awaitingInformation().provideInformation(claimant(), UUID.randomUUID(), "x", NOW),
                    ResourceNotFoundException.class, "INFORMATION_REQUEST_NOT_FOUND");
        }

        @Test
        void aRequestCanOnlyBeAnsweredOnce() {
            Claim claim = awaitingInformation();
            claim.provideInformation(claimant(), REQUEST_ID, "first", NOW);
            assertFails(() -> claim.provideInformation(claimant(), REQUEST_ID, "second", NOW),
                    DomainConflictException.class, "INFORMATION_REQUEST_NOT_OPEN");
        }

        @Test
        void answerIsRequired() {
            assertFails(() -> awaitingInformation().provideInformation(claimant(), REQUEST_ID, " ", NOW),
                    DomainRuleViolationException.class, "FIELD_REQUIRED");
        }
    }

    @Nested
    class Reserve {

        @Test
        void handlerCanRevalueReserveAndItIsAudited() {
            Claim claim = underReview();
            claim.pullPendingEvents();

            claim.changeReserve(handler(), new BigDecimal("6000"), "Workshop quote", NOW);

            assertThat(claim.getReserve()).isEqualTo(sgd("6000"));
            assertThat(claim.getReserveMovements()).last()
                    .satisfies(m -> {
                        assertThat(m.previous()).isEqualTo(sgd("4500"));
                        assertThat(m.current()).isEqualTo(sgd("6000"));
                        assertThat(m.reason()).isEqualTo("Workshop quote");
                    });
            assertThat(claim.pullPendingEvents()).singleElement()
                    .isInstanceOfSatisfying(ClaimEvent.ReserveChanged.class, e -> {
                        assertThat(e.previous()).isEqualTo(sgd("4500"));
                        assertThat(e.current()).isEqualTo(sgd("6000"));
                    });
        }

        @Test
        void canAlsoRevalueWhileAwaitingInformation() {
            Claim claim = awaitingInformation();
            claim.changeReserve(handler(), new BigDecimal("5000"), "Interim", NOW);
            assertThat(claim.getReserve()).isEqualTo(sgd("5000"));
        }

        @Test
        void reserveCannotExceedMaximumPayable() {
            assertFails(() -> underReview().changeReserve(handler(), new BigDecimal("79400.01"), "x", NOW),
                    DomainRuleViolationException.class, "RESERVE_EXCEEDS_COVER");
        }

        @Test
        void reserveCannotBeNegative() {
            assertFails(() -> underReview().changeReserve(handler(), new BigDecimal("-1"), "x", NOW),
                    DomainRuleViolationException.class, "RESERVE_NEGATIVE");
        }

        @Test
        void reserveIsFrozenOnceDecided() {
            assertFails(() -> approved().changeReserve(handler(), new BigDecimal("1"), "x", NOW),
                    DomainConflictException.class, "RESERVE_NOT_CHANGEABLE");
        }

        @Test
        void reasonIsRequired() {
            assertFails(() -> underReview().changeReserve(handler(), new BigDecimal("1"), "", NOW),
                    DomainRuleViolationException.class, "FIELD_REQUIRED");
        }
    }

    @Nested
    class Decisions {

        @Test
        void approvalRecordsDecisionAndAlignsReserve() {
            Claim claim = underReview();
            claim.pullPendingEvents();

            claim.approve(handler(), new BigDecimal("4200"), "Verified", NOW);

            assertThat(claim.getStatus()).isEqualTo(ClaimStatus.APPROVED);
            assertThat(claim.getApprovedAmount()).isEqualTo(sgd("4200"));
            assertThat(claim.getReserve()).isEqualTo(sgd("4200"));
            assertThat(claim.getDecision().outcome()).isEqualTo(DecisionOutcome.APPROVED);
            assertThat(claim.getDecision().decidedBy()).isEqualTo(HANDLER_ID);
            assertThat(claim.pullPendingEvents()).singleElement()
                    .isInstanceOfSatisfying(ClaimEvent.ClaimApproved.class,
                            e -> assertThat(e.amount()).isEqualTo(sgd("4200")));
        }

        @Test
        void approvedAmountCanEqualMaximumPayable() {
            Claim claim = underReview();
            claim.approve(handler(), new BigDecimal("79400"), null, NOW);
            assertThat(claim.getApprovedAmount()).isEqualTo(sgd("79400"));
        }

        @Test
        void approvedAmountCannotExceedSumInsuredLessExcess() {
            assertFails(() -> underReview().approve(handler(), new BigDecimal("79400.01"), null, NOW),
                    DomainRuleViolationException.class, "AMOUNT_EXCEEDS_COVER");
        }

        @Test
        void approvalNeedsAPositiveAmount() {
            assertFails(() -> underReview().approve(handler(), null, null, NOW),
                    DomainRuleViolationException.class, "AMOUNT_REQUIRED");
            assertFails(() -> underReview().approve(handler(), BigDecimal.ZERO, null, NOW),
                    DomainRuleViolationException.class, "AMOUNT_NOT_POSITIVE");
        }

        @Test
        void cannotDecideWhileAwaitingInformation() {
            assertFails(() -> awaitingInformation().approve(handler(), new BigDecimal("10"), null, NOW),
                    DomainConflictException.class, "CLAIM_ILLEGAL_TRANSITION");
        }

        @Test
        void unassignedHandlerCannotDecide() {
            assertFails(() -> submitted().approve(handler(), new BigDecimal("10"), null, NOW),
                    ActionForbiddenException.class, "NOT_ASSIGNED_HANDLER");
            assertFails(() -> underReview().reject(otherHandler(), RejectionReason.OTHER, null, NOW),
                    ActionForbiddenException.class, "NOT_ASSIGNED_HANDLER");
        }

        @Test
        void rejectionRequiresAReasonCode() {
            assertFails(() -> underReview().reject(handler(), null, "no reason", NOW),
                    DomainRuleViolationException.class, "REASON_REQUIRED");
        }

        @Test
        void rejectionReleasesTheReserve() {
            Claim claim = underReview();
            claim.pullPendingEvents();

            claim.reject(handler(), RejectionReason.POLICY_EXCLUSION, "Wear and tear", NOW);

            assertThat(claim.getStatus()).isEqualTo(ClaimStatus.REJECTED);
            assertThat(claim.getReserve().isZero()).isTrue();
            assertThat(claim.getDecision().reason()).isEqualTo(RejectionReason.POLICY_EXCLUSION);
            assertThat(claim.pullPendingEvents()).singleElement()
                    .isInstanceOfSatisfying(ClaimEvent.ClaimRejected.class,
                            e -> assertThat(e.reasonCode()).isEqualTo("POLICY_EXCLUSION"));
        }
    }

    @Nested
    class SettlementAndWithdrawal {

        @Test
        void settlementPaysApprovedAmountAndReleasesReserve() {
            Claim claim = approved();
            claim.pullPendingEvents();

            claim.settle(handler(), "PAY-1", NOW);

            assertThat(claim.getStatus()).isEqualTo(ClaimStatus.SETTLED);
            assertThat(claim.getPaymentReference()).isEqualTo("PAY-1");
            assertThat(claim.getReserve().isZero()).isTrue();
            assertThat(claim.pullPendingEvents()).singleElement()
                    .isInstanceOfSatisfying(ClaimEvent.ClaimSettled.class,
                            e -> assertThat(e.amount()).isEqualTo(sgd("4200")));
        }

        @Test
        void cannotSettleBeforeApproval() {
            assertFails(() -> underReview().settle(handler(), null, NOW), DomainConflictException.class,
                    "CLAIM_ILLEGAL_TRANSITION");
        }

        @Test
        void claimantCanWithdrawBeforePickUp() {
            Claim claim = submitted();
            claim.pullPendingEvents();

            claim.withdraw(claimant(), null, NOW);

            assertThat(claim.getStatus()).isEqualTo(ClaimStatus.WITHDRAWN);
            assertThat(claim.getReserve().isZero()).isTrue();
            assertThat(claim.getStatusChanges()).last()
                    .satisfies(c -> assertThat(c.reason()).isEqualTo("Withdrawn by claimant"));
            assertThat(claim.pullPendingEvents()).singleElement().isInstanceOf(ClaimEvent.ClaimWithdrawn.class);
        }

        @Test
        void cannotWithdrawOncePickedUp() {
            assertFails(() -> underReview().withdraw(claimant(), "changed mind", NOW), DomainConflictException.class,
                    "CLAIM_ILLEGAL_TRANSITION");
        }

        @Test
        void onlyTheOwnerCanWithdraw() {
            assertFails(() -> submitted().withdraw(otherClaimant(), null, NOW), ActionForbiddenException.class,
                    "NOT_CLAIM_OWNER");
            assertFails(() -> submitted().withdraw(handler(), null, NOW), ActionForbiddenException.class,
                    "ROLE_NOT_PERMITTED");
        }
    }

    @Nested
    class VisibilityAndActions {

        @Test
        void visibilityFollowsOwnershipAndMarket() {
            Claim claim = submitted();
            assertThat(claim.isVisibleTo(claimant())).isTrue();
            assertThat(claim.isVisibleTo(otherClaimant())).isFalse();
            assertThat(claim.isVisibleTo(handler())).isTrue();
            assertThat(claim.isVisibleTo(handlerIn(Market.AU))).isFalse();
            assertThat(claim.isVisibleTo(manager())).isTrue();
            assertThat(claim.isVisibleTo(regionalManager())).isTrue();
        }

        @Test
        void allowedActionsReflectStateAndActor() {
            assertThat(submitted().allowedActions(claimant())).containsExactly(ClaimAction.WITHDRAW);
            assertThat(submitted().allowedActions(handler())).containsExactly(ClaimAction.PICK_UP);
            assertThat(submitted().allowedActions(handlerIn(Market.HK))).isEmpty();
            assertThat(underReview().allowedActions(handler())).containsExactlyInAnyOrder(
                    ClaimAction.REQUEST_INFORMATION, ClaimAction.CHANGE_RESERVE, ClaimAction.DECIDE);
            assertThat(underReview().allowedActions(otherHandler())).isEmpty();
            assertThat(underReview().allowedActions(claimant())).isEmpty();
            assertThat(awaitingInformation().allowedActions(claimant())).containsExactly(ClaimAction.RESPOND);
            assertThat(awaitingInformation().allowedActions(handler())).containsExactly(ClaimAction.CHANGE_RESERVE);
            assertThat(approved().allowedActions(handler())).containsExactly(ClaimAction.SETTLE);
            assertThat(approved().allowedActions(manager())).isEmpty();
        }
    }

    @Test
    void fullLifecycleProducesOrderedEventsAndCompleteAuditTrail() {
        Claim claim = submitted();
        claim.pickUp(handler(), NOW);
        claim.requestInformation(handler(), REQUEST_ID, "Photos", NOW);
        claim.provideInformation(claimant(), REQUEST_ID, "Sent", NOW);
        claim.changeReserve(handler(), new BigDecimal("5000"), "Quote", NOW);
        claim.approve(handler(), new BigDecimal("4800"), null, NOW);
        claim.settle(handler(), "PAY-9", NOW);

        assertThat(claim.pullPendingEvents())
                .extracting(ClaimEvent::eventType, ClaimEvent::sequence)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("ClaimSubmitted", 1L),
                        org.assertj.core.groups.Tuple.tuple("ClaimAssigned", 2L),
                        org.assertj.core.groups.Tuple.tuple("InformationRequested", 3L),
                        org.assertj.core.groups.Tuple.tuple("InformationProvided", 4L),
                        org.assertj.core.groups.Tuple.tuple("ReserveChanged", 5L),
                        org.assertj.core.groups.Tuple.tuple("ClaimApproved", 6L),
                        org.assertj.core.groups.Tuple.tuple("ClaimSettled", 7L));
        assertThat(claim.pullPendingEvents()).isEmpty();
        assertThat(claim.getStatusChanges()).extracting(StatusChange::to).containsExactly(
                ClaimStatus.SUBMITTED, ClaimStatus.UNDER_REVIEW, ClaimStatus.AWAITING_INFORMATION,
                ClaimStatus.UNDER_REVIEW, ClaimStatus.APPROVED, ClaimStatus.SETTLED);
        assertThat(claim.getEventSequence()).isEqualTo(7);
    }

    @Test
    void snapshotRoundTripPreservesState() {
        Claim original = approved();
        Claim copy = Claim.fromSnapshot(new Claim.Snapshot(original.getId(), original.getClaimNumber(),
                original.getPolicyId(), original.getPolicyNumber(), original.getClaimantId(),
                original.getClaimantName(), original.getType(), original.getMarket(), original.getIncidentDate(),
                original.getReportedAt(), original.getDescription(), original.getLocation(),
                original.getEstimatedLoss(), original.getMaximumPayable(), 3L, original.getStatus(),
                original.getAssignedHandlerId(), original.getReserve(), original.getApprovedAmount(),
                original.getDecision(), original.getPaymentReference(), original.getUpdatedAt(),
                original.getEventSequence(), original.getStatusChanges(), original.getInformationRequests(),
                original.getReserveMovements()));

        assertThat(copy.getVersion()).isEqualTo(3L);
        assertThat(copy.getStatus()).isEqualTo(ClaimStatus.APPROVED);
        assertThat(copy.pullPendingEvents()).isEmpty();
        copy.settle(handler(), "PAY-2", NOW);
        assertThat(copy.pullPendingEvents()).singleElement().extracting(ClaimEvent::sequence).isEqualTo(4L);
        assertThat(copy.getLocation()).isEqualTo("Orchard Road");
        assertThat(copy.getDescription()).isEqualTo("Rear-ended at a traffic light");
        assertThat(copy.getUpdatedAt()).isEqualTo(NOW);
    }
}
