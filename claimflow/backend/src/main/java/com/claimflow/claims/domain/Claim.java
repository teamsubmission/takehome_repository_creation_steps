package com.claimflow.claims.domain;

import com.claimflow.shared.domain.ActionForbiddenException;
import com.claimflow.shared.domain.Actor;
import com.claimflow.shared.domain.DomainConflictException;
import com.claimflow.shared.domain.DomainRuleViolationException;
import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.Money;
import com.claimflow.shared.domain.ProductType;
import com.claimflow.shared.domain.ResourceNotFoundException;
import com.claimflow.shared.domain.Role;
import com.claimflow.shared.events.ClaimEvent;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * One insurance claim, and ALL the business rules about it. Start reading the code here.
 *
 * <h2>Beginner's guide</h2>
 * This is plain Java: no Spring, no database, no HTTP. That is deliberate. The rules of the
 * business ("only the assigned handler may approve", "you cannot pay more than the policy covers")
 * live in one place and can be unit-tested in milliseconds (see {@code ClaimTest}).
 *
 * <p>In Domain-Driven Design terms this is an <b>aggregate root</b>: the claim plus the things it
 * owns (status history, information requests, reserve movements) are always changed together,
 * and only through the public methods below. Nobody outside may set {@code status} directly.
 *
 * <p><b>Life of a claim</b> (the allowed moves are listed in {@link ClaimStatus}):
 * <pre>
 *   submit()            -> SUBMITTED
 *   pickUp()            SUBMITTED            -> UNDER_REVIEW
 *   requestInformation  UNDER_REVIEW         -> AWAITING_INFORMATION
 *   provideInformation  AWAITING_INFORMATION -> UNDER_REVIEW
 *   approve() / reject  UNDER_REVIEW         -> APPROVED / REJECTED
 *   settle()            APPROVED             -> SETTLED
 *   withdraw()          SUBMITTED            -> WITHDRAWN
 * </pre>
 *
 * <p><b>Every command method follows the same recipe:</b>
 * <ol>
 *   <li>Check WHO is acting. Wrong role or not your claim: {@link ActionForbiddenException}, HTTP 403.</li>
 *   <li>Check the MOVE is legal from the current status: {@link DomainConflictException}, HTTP 409.</li>
 *   <li>Check the BUSINESS RULES (amounts, dates): {@link DomainRuleViolationException}, HTTP 422.</li>
 *   <li>Change the state and append a {@link StatusChange} row to the audit trail.</li>
 *   <li>{@code raise(...)} one {@link ClaimEvent}, e.g. "ClaimApproved". The event is only kept in
 *       memory here; the repository saves it to the "outbox" table in the same database
 *       transaction as the claim, and a background job later publishes it to Kafka.</li>
 * </ol>
 * Who-checks come before state-checks so a stranger can't learn a claim's status from the error.
 */
public final class Claim {

    private final UUID id;
    private final ClaimNumber claimNumber;
    private final UUID policyId;
    private final String policyNumber;
    private final UUID claimantId;
    private final String claimantName;
    private final ProductType type;
    private final Market market;
    private final LocalDate incidentDate;
    private final Instant reportedAt;
    private final String description;
    private final String location;
    private final Money estimatedLoss;
    private final Money maximumPayable;
    private final long version;

    private ClaimStatus status;
    private UUID assignedHandlerId;
    private Money reserve;
    private Money approvedAmount;
    private Decision decision;
    private String paymentReference;
    private Instant updatedAt;
    private long eventSequence;

    private final List<StatusChange> statusChanges;
    private final List<InformationRequest> informationRequests;
    private final List<ReserveMovement> reserveMovements;
    /** Events raised by commands but not yet handed to the repository (see {@link #pullPendingEvents()}). */
    private final List<ClaimEvent> pendingEvents = new ArrayList<>();

    // The constructor is private: a claim is created either by submit() (a brand-new claim, with all
    // rules checked) or by fromSnapshot() (re-building one that was already saved in the database).
    private Claim(Snapshot s) {
        this.id = Objects.requireNonNull(s.id(), "id");
        this.claimNumber = Objects.requireNonNull(s.claimNumber(), "claimNumber");
        this.policyId = Objects.requireNonNull(s.policyId(), "policyId");
        this.policyNumber = Objects.requireNonNull(s.policyNumber(), "policyNumber");
        this.claimantId = Objects.requireNonNull(s.claimantId(), "claimantId");
        this.claimantName = Objects.requireNonNull(s.claimantName(), "claimantName");
        this.type = Objects.requireNonNull(s.type(), "type");
        this.market = Objects.requireNonNull(s.market(), "market");
        this.incidentDate = Objects.requireNonNull(s.incidentDate(), "incidentDate");
        this.reportedAt = Objects.requireNonNull(s.reportedAt(), "reportedAt");
        this.description = Objects.requireNonNull(s.description(), "description");
        this.location = Objects.requireNonNull(s.location(), "location");
        this.estimatedLoss = Objects.requireNonNull(s.estimatedLoss(), "estimatedLoss");
        this.maximumPayable = Objects.requireNonNull(s.maximumPayable(), "maximumPayable");
        this.version = s.version();
        this.status = Objects.requireNonNull(s.status(), "status");
        this.assignedHandlerId = s.assignedHandlerId();
        this.reserve = Objects.requireNonNull(s.reserve(), "reserve");
        this.approvedAmount = s.approvedAmount();
        this.decision = s.decision();
        this.paymentReference = s.paymentReference();
        this.updatedAt = Objects.requireNonNull(s.updatedAt(), "updatedAt");
        this.eventSequence = s.eventSequence();
        this.statusChanges = new ArrayList<>(s.statusChanges());
        this.informationRequests = new ArrayList<>(s.informationRequests());
        this.reserveMovements = new ArrayList<>(s.reserveMovements());
    }

    /** Rebuilds a claim from persistence. Raises no events. */
    public static Claim fromSnapshot(Snapshot snapshot) {
        return new Claim(snapshot);
    }

    /**
     * "First notice of loss": a policyholder reports an incident and a new claim is born.
     *
     * <p>The claim starts with a <b>reserve</b>: the money the insurer sets aside for it. The
     * starting reserve is {@code min(estimatedLoss, sumInsured - excess)}. We trust the claimant's
     * estimate, but never reserve more than the policy could ever pay out.
     * Example: estimate 4,500, sum insured 80,000, excess 600, so the reserve is 4,500.
     *
     * @param cover  what the policy covers (limits, dates, product), looked up by the use case
     * @param report what the claimant told us (date, description, estimate)
     * @param now    the current time, passed in rather than read from the clock so tests can fix it
     */
    public static Claim submit(UUID id, ClaimNumber number, Cover cover, Actor claimant, IncidentReport report,
                               Instant now) {
        // 1. Who: only the policyholder themself can report a claim on the policy.
        requireRole(claimant, Role.CLAIMANT);
        if (!cover.holderId().equals(claimant.id())) {
            throw new DomainRuleViolationException("NOT_POLICY_HOLDER",
                    "Only the policyholder can report a claim on policy " + cover.policyNumber());
        }
        // 2. Business rules. "Today" is the date in the policy's market (e.g. Sydney time for AU), not server time.
        LocalDate today = LocalDate.ofInstant(now, cover.market().zone());
        if (report.incidentDate().isAfter(today)) {
            throw new DomainRuleViolationException("INCIDENT_IN_FUTURE", "Incident date cannot be in the future");
        }
        // Policy active on the incident date and the right product (motor vs property)? Throws 422 if not.
        cover.assertCovers(report.type(), report.incidentDate());
        Money estimate = positiveAmount(report.estimatedLoss(), cover, "ESTIMATED_LOSS_INVALID");
        Money initialReserve = estimate.min(cover.maximumPayable());   // the formula reserve
        Money zero = Money.zero(cover.currency());

        // 3. Build the claim in status SUBMITTED, then record the audit trail and the event.
        Claim claim = new Claim(new Snapshot(id, number, cover.policyId(), cover.policyNumber(), cover.holderId(),
                cover.holderName(), report.type(), cover.market(), report.incidentDate(), now,
                requireText(report.description(), "description"), requireText(report.location(), "location"),
                estimate, cover.maximumPayable(), 0L, ClaimStatus.SUBMITTED, null, initialReserve, null, null, null,
                now, 0L, List.of(), List.of(), List.of()));

        claim.statusChanges.add(new StatusChange(null, ClaimStatus.SUBMITTED, claimant.id(), "First notice of loss", now));
        claim.reserveMovements.add(new ReserveMovement(zero, initialReserve,
                "Initial formula reserve: min(estimated loss, sum insured - excess)", Actor.SYSTEM_ID, now));
        claim.raise(new ClaimEvent.ClaimSubmitted(id, number.value(), claimant.id(), claim.nextSequence(), now,
                cover.policyId(), report.type(), cover.market(), report.incidentDate(), initialReserve));
        return claim;
    }

    /**
     * A handler takes ownership of a new claim ("assigns it to themself").
     * If two handlers click "Pick up" at the same moment, only one can win: the second one either
     * sees the claim is no longer SUBMITTED (409 here), or loses the database version check when
     * saving (also 409, see {@code JpaClaimRepository.save}).
     */
    public void pickUp(Actor handler, Instant now) {
        requireRole(handler, Role.HANDLER);
        if (!handler.covers(market)) {
            throw new ActionForbiddenException("OUT_OF_MARKET", "Handler cannot pick up claims outside their market");
        }
        transitionTo(ClaimStatus.UNDER_REVIEW, handler, "Picked up for review", now);
        this.assignedHandlerId = handler.id();
        raise(new ClaimEvent.ClaimAssigned(id, claimNumber.value(), claimantId, nextSequence(), now, handler.id()));
    }

    /** The assigned handler asks the claimant a question; the claim waits for the answer. */
    public InformationRequest requestInformation(Actor handler, UUID requestId, String question, Instant now) {
        requireAssignedHandler(handler);
        String text = requireText(question, "question");
        transitionTo(ClaimStatus.AWAITING_INFORMATION, handler, "Information requested", now);
        InformationRequest request = new InformationRequest(requestId, text, handler.id(), now);
        informationRequests.add(request);
        raise(new ClaimEvent.InformationRequested(id, claimNumber.value(), claimantId, nextSequence(), now,
                requestId, text));
        return request;
    }

    /** The claimant answers an open question; the claim goes back to the handler for review. */
    public void provideInformation(Actor claimant, UUID requestId, String response, Instant now) {
        requireOwner(claimant);
        InformationRequest request = informationRequest(requestId);
        if (!request.isOpen()) {
            throw new DomainConflictException("INFORMATION_REQUEST_NOT_OPEN",
                    "Information request " + requestId + " has already been answered");
        }
        String text = requireText(response, "response");
        transitionTo(ClaimStatus.UNDER_REVIEW, claimant, "Information provided", now);
        request.answer(text, now);
        raise(new ClaimEvent.InformationProvided(id, claimNumber.value(), claimantId, nextSequence(), now, requestId));
    }

    /**
     * The handler updates how much money to set aside, e.g. after a repair quote arrives.
     * The status does not change, but the move is still recorded in the reserve history.
     */
    public void changeReserve(Actor handler, BigDecimal newAmount, String reason, Instant now) {
        requireAssignedHandler(handler);
        if (status != ClaimStatus.UNDER_REVIEW && status != ClaimStatus.AWAITING_INFORMATION) {
            throw new DomainConflictException("RESERVE_NOT_CHANGEABLE",
                    "Reserve can only be changed while a claim is being assessed (status " + status + ")");
        }
        Money amount = Money.of(newAmount, reserve.currency());
        if (amount.isNegative()) {
            throw new DomainRuleViolationException("RESERVE_NEGATIVE", "Reserve cannot be negative");
        }
        if (amount.isGreaterThan(maximumPayable)) {
            throw new DomainRuleViolationException("RESERVE_EXCEEDS_COVER",
                    "Reserve " + amount + " exceeds the maximum payable " + maximumPayable);
        }
        Money previous = reserve;
        moveReserve(amount, requireText(reason, "reason"), handler, now);
        touch(now);
        raise(new ClaimEvent.ReserveChanged(id, claimNumber.value(), claimantId, nextSequence(), now, previous,
                amount, reason));
    }

    /**
     * The handler agrees to pay {@code amountValue}. It must be positive and no more than
     * "sum insured minus excess" (try approving 100,000 on an 80,000 policy: 422 AMOUNT_EXCEEDS_COVER).
     * The reserve is then set to exactly the approved amount.
     */
    public void approve(Actor handler, BigDecimal amountValue, String notes, Instant now) {
        requireAssignedHandler(handler);          // 403 if not the assigned handler
        requireTransition(ClaimStatus.APPROVED);  // 409 if not UNDER_REVIEW
        // 422 checks follow: amount present, positive, within cover.
        if (amountValue == null) {
            throw new DomainRuleViolationException("AMOUNT_REQUIRED", "An approved amount is required");
        }
        Money amount = Money.of(amountValue, reserve.currency());
        if (!amount.isPositive()) {
            throw new DomainRuleViolationException("AMOUNT_NOT_POSITIVE", "Approved amount must be positive");
        }
        if (amount.isGreaterThan(maximumPayable)) {
            throw new DomainRuleViolationException("AMOUNT_EXCEEDS_COVER",
                    "Approved amount " + amount + " exceeds sum insured less excess (" + maximumPayable + ")");
        }
        transitionTo(ClaimStatus.APPROVED, handler, notes, now);
        this.approvedAmount = amount;
        this.decision = new Decision(DecisionOutcome.APPROVED, amount, null, notes, handler.id(), now);
        moveReserve(amount, "Reserve aligned to approved amount", handler, now);
        raise(new ClaimEvent.ClaimApproved(id, claimNumber.value(), claimantId, nextSequence(), now, amount));
    }

    /** The handler declines the claim with a reason code; nothing is owed, so the reserve drops to zero. */
    public void reject(Actor handler, RejectionReason reason, String notes, Instant now) {
        requireAssignedHandler(handler);
        requireTransition(ClaimStatus.REJECTED);
        if (reason == null) {
            throw new DomainRuleViolationException("REASON_REQUIRED", "A rejection reason code is required");
        }
        transitionTo(ClaimStatus.REJECTED, handler, reason.name(), now);
        this.decision = new Decision(DecisionOutcome.REJECTED, null, reason, notes, handler.id(), now);
        moveReserve(Money.zero(reserve.currency()), "Claim rejected", handler, now);
        raise(new ClaimEvent.ClaimRejected(id, claimNumber.value(), claimantId, nextSequence(), now, reason.name()));
    }

    /** Payment made: the claim is closed and its reserve released (no more money is owed). */
    public void settle(Actor handler, String reference, Instant now) {
        requireAssignedHandler(handler);
        transitionTo(ClaimStatus.SETTLED, handler, "Settled", now);
        this.paymentReference = reference;
        moveReserve(Money.zero(reserve.currency()), "Claim settled", handler, now);
        raise(new ClaimEvent.ClaimSettled(id, claimNumber.value(), claimantId, nextSequence(), now, approvedAmount));
    }

    /** The claimant changes their mind. Only possible before a handler has picked the claim up. */
    public void withdraw(Actor claimant, String reason, Instant now) {
        requireOwner(claimant);
        transitionTo(ClaimStatus.WITHDRAWN, claimant, reason == null || reason.isBlank() ? "Withdrawn by claimant" : reason, now);
        moveReserve(Money.zero(reserve.currency()), "Claim withdrawn", claimant, now);
        raise(new ClaimEvent.ClaimWithdrawn(id, claimNumber.value(), claimantId, nextSequence(), now));
    }

    /** Claimants see only their own claims; staff see claims in their market (regional managers: all). */
    public boolean isVisibleTo(Actor actor) {
        if (actor.is(Role.CLAIMANT)) {
            return claimantId.equals(actor.id());
        }
        return actor.covers(market);
    }

    /**
     * Which buttons should this user see for this claim right now? The API returns this list as
     * {@code allowedActions}, and the Angular screen simply shows a button per action. So the UI never
     * has to re-implement the rules above. Keep it in step with the checks in the command methods
     * when you change a rule; {@code ClaimTest.allowedActionsReflectStateAndActor} pins it per status.
     */
    public Set<ClaimAction> allowedActions(Actor actor) {
        Set<ClaimAction> actions = EnumSet.noneOf(ClaimAction.class);
        if (actor.is(Role.CLAIMANT) && claimantId.equals(actor.id())) {
            if (status == ClaimStatus.SUBMITTED) {
                actions.add(ClaimAction.WITHDRAW);
            }
            if (status == ClaimStatus.AWAITING_INFORMATION) {
                actions.add(ClaimAction.RESPOND);
            }
        }
        if (actor.is(Role.HANDLER) && actor.covers(market)) {
            if (status == ClaimStatus.SUBMITTED) {
                actions.add(ClaimAction.PICK_UP);
            }
            if (actor.id().equals(assignedHandlerId)) {
                switch (status) {
                    case UNDER_REVIEW -> actions.addAll(EnumSet.of(
                            ClaimAction.REQUEST_INFORMATION, ClaimAction.CHANGE_RESERVE, ClaimAction.DECIDE));
                    case AWAITING_INFORMATION -> actions.add(ClaimAction.CHANGE_RESERVE);
                    case APPROVED -> actions.add(ClaimAction.SETTLE);
                    default -> { }
                }
            }
        }
        return actions;
    }

    public InformationRequest informationRequest(UUID requestId) {
        return informationRequests.stream()
                .filter(r -> r.getId().equals(requestId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("INFORMATION_REQUEST_NOT_FOUND",
                        "Information request " + requestId + " not found on claim " + claimNumber.value()));
    }

    /** Hands the events raised since the last call to the caller (the repository) and clears them. */
    public List<ClaimEvent> pullPendingEvents() {
        List<ClaimEvent> events = List.copyOf(pendingEvents);
        pendingEvents.clear();
        return events;
    }

    // ---- internals ---------------------------------------------------------------------------

    /** Move to {@code target} (if legal) and write the move into the audit trail. */
    private void transitionTo(ClaimStatus target, Actor actor, String reason, Instant now) {
        requireTransition(target);
        statusChanges.add(new StatusChange(status, target, actor.id(), reason, now));
        status = target;
        touch(now);
    }

    private void requireTransition(ClaimStatus target) {
        if (!status.canTransitionTo(target)) {
            throw new DomainConflictException("CLAIM_ILLEGAL_TRANSITION",
                    "Cannot move claim " + claimNumber.value() + " from " + status + " to " + target);
        }
    }

    private void moveReserve(Money amount, String reason, Actor actor, Instant now) {
        reserveMovements.add(new ReserveMovement(reserve, amount, reason, actor.id(), now));
        reserve = amount;
    }

    private void touch(Instant now) {
        updatedAt = now;
    }

    private void raise(ClaimEvent event) {
        pendingEvents.add(event);
    }

    /**
     * Each event gets a per-claim number (1, 2, 3, …). Consumers use it to ignore an event they have
     * already applied, or one that arrives out of order.
     */
    private long nextSequence() {
        return ++eventSequence;
    }

    private void requireAssignedHandler(Actor actor) {
        requireRole(actor, Role.HANDLER);
        if (!actor.id().equals(assignedHandlerId)) {
            throw new ActionForbiddenException("NOT_ASSIGNED_HANDLER",
                    "Only the assigned handler can act on claim " + claimNumber.value());
        }
    }

    private void requireOwner(Actor actor) {
        requireRole(actor, Role.CLAIMANT);
        if (!claimantId.equals(actor.id())) {
            throw new ActionForbiddenException("NOT_CLAIM_OWNER", "Only the claimant can act on this claim");
        }
    }

    private static void requireRole(Actor actor, Role role) {
        if (!actor.is(role)) {
            throw new ActionForbiddenException("ROLE_NOT_PERMITTED", "Action requires role " + role);
        }
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new DomainRuleViolationException("FIELD_REQUIRED", field + " is required");
        }
        return value.strip();
    }

    private static Money positiveAmount(BigDecimal value, Cover cover, String code) {
        if (value == null || value.signum() <= 0) {
            throw new DomainRuleViolationException(code, "Amount must be positive");
        }
        return Money.of(value, cover.currency());
    }

    // ---- read accessors (JavaBean style so MapStruct can map them) ----------------------------

    public UUID getId() {
        return id;
    }

    public ClaimNumber getClaimNumber() {
        return claimNumber;
    }

    public UUID getPolicyId() {
        return policyId;
    }

    public String getPolicyNumber() {
        return policyNumber;
    }

    public UUID getClaimantId() {
        return claimantId;
    }

    public String getClaimantName() {
        return claimantName;
    }

    public ProductType getType() {
        return type;
    }

    public Market getMarket() {
        return market;
    }

    public LocalDate getIncidentDate() {
        return incidentDate;
    }

    public Instant getReportedAt() {
        return reportedAt;
    }

    public String getDescription() {
        return description;
    }

    public String getLocation() {
        return location;
    }

    public Money getEstimatedLoss() {
        return estimatedLoss;
    }

    public Money getMaximumPayable() {
        return maximumPayable;
    }

    public long getVersion() {
        return version;
    }

    public ClaimStatus getStatus() {
        return status;
    }

    public UUID getAssignedHandlerId() {
        return assignedHandlerId;
    }

    public Money getReserve() {
        return reserve;
    }

    public Money getApprovedAmount() {
        return approvedAmount;
    }

    public Decision getDecision() {
        return decision;
    }

    public String getPaymentReference() {
        return paymentReference;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public long getEventSequence() {
        return eventSequence;
    }

    public List<StatusChange> getStatusChanges() {
        return Collections.unmodifiableList(statusChanges);
    }

    public List<InformationRequest> getInformationRequests() {
        return Collections.unmodifiableList(informationRequests);
    }

    public List<ReserveMovement> getReserveMovements() {
        return Collections.unmodifiableList(reserveMovements);
    }

    /** Full persisted state of a claim, used to rehydrate the aggregate. */
    public record Snapshot(UUID id, ClaimNumber claimNumber, UUID policyId, String policyNumber, UUID claimantId,
                           String claimantName, ProductType type, Market market, LocalDate incidentDate,
                           Instant reportedAt, String description, String location, Money estimatedLoss,
                           Money maximumPayable, long version, ClaimStatus status, UUID assignedHandlerId,
                           Money reserve, Money approvedAmount, Decision decision, String paymentReference,
                           Instant updatedAt, long eventSequence, List<StatusChange> statusChanges,
                           List<InformationRequest> informationRequests, List<ReserveMovement> reserveMovements) {
    }
}
