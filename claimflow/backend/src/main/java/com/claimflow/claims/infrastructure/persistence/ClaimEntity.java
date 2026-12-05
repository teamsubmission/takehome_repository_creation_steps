package com.claimflow.claims.infrastructure.persistence;

import com.claimflow.claims.domain.ClaimStatus;
import com.claimflow.claims.domain.DecisionOutcome;
import com.claimflow.claims.domain.RejectionReason;
import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.ProductType;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Persistence shape of a claim. No behaviour: the domain {@code Claim} owns every rule. */
@Entity
@Table(name = "claim")
public class ClaimEntity {

    @Id
    private UUID id;

    @Version
    private Long version;

    @Column(name = "claim_number", nullable = false, updatable = false)
    private String claimNumber;
    @Column(name = "policy_id", nullable = false, updatable = false)
    private UUID policyId;
    @Column(name = "policy_number", nullable = false, updatable = false)
    private String policyNumber;
    @Column(name = "claimant_id", nullable = false, updatable = false)
    private UUID claimantId;
    @Column(name = "claimant_name", nullable = false, updatable = false)
    private String claimantName;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private ProductType type;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Market market;
    @Column(nullable = false, updatable = false)
    private String currency;
    @Column(name = "incident_date", nullable = false, updatable = false)
    private LocalDate incidentDate;
    @Column(name = "reported_at", nullable = false, updatable = false)
    private Instant reportedAt;
    @Column(nullable = false, updatable = false)
    private String description;
    @Column(nullable = false, updatable = false)
    private String location;
    @Column(name = "estimated_loss", nullable = false, updatable = false)
    private BigDecimal estimatedLoss;
    @Column(name = "maximum_payable", nullable = false, updatable = false)
    private BigDecimal maximumPayable;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ClaimStatus status;
    @Column(name = "assigned_handler_id")
    private UUID assignedHandlerId;
    @Column(name = "reserve_amount", nullable = false)
    private BigDecimal reserveAmount;
    @Column(name = "approved_amount")
    private BigDecimal approvedAmount;
    @Enumerated(EnumType.STRING)
    @Column(name = "decision_outcome")
    private DecisionOutcome decisionOutcome;
    @Column(name = "decision_amount")
    private BigDecimal decisionAmount;
    @Enumerated(EnumType.STRING)
    @Column(name = "decision_reason")
    private RejectionReason decisionReason;
    @Column(name = "decision_notes")
    private String decisionNotes;
    @Column(name = "decided_by")
    private UUID decidedBy;
    @Column(name = "decided_at")
    private Instant decidedAt;
    @Column(name = "payment_reference")
    private String paymentReference;
    @Column(name = "event_sequence", nullable = false)
    private long eventSequence;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "claim", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<StatusChangeEntity> statusChanges = new ArrayList<>();

    @OneToMany(mappedBy = "claim", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("requestedAt")
    private List<InformationRequestEntity> informationRequests = new ArrayList<>();

    @OneToMany(mappedBy = "claim", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<ReserveMovementEntity> reserveMovements = new ArrayList<>();

    protected ClaimEntity() {
    }

    static ClaimEntity newClaim(UUID id) {
        ClaimEntity entity = new ClaimEntity();
        entity.id = id;
        return entity;
    }

    // Immutable-after-insert fields are set once by the mapper.
    void initialise(String claimNumber, UUID policyId, String policyNumber, UUID claimantId, String claimantName,
                    ProductType type, Market market, String currency, LocalDate incidentDate, Instant reportedAt,
                    String description, String location, BigDecimal estimatedLoss, BigDecimal maximumPayable) {
        this.claimNumber = claimNumber;
        this.policyId = policyId;
        this.policyNumber = policyNumber;
        this.claimantId = claimantId;
        this.claimantName = claimantName;
        this.type = type;
        this.market = market;
        this.currency = currency;
        this.incidentDate = incidentDate;
        this.reportedAt = reportedAt;
        this.createdAt = reportedAt;
        this.description = description;
        this.location = location;
        this.estimatedLoss = estimatedLoss;
        this.maximumPayable = maximumPayable;
    }

    void updateState(ClaimStatus status, UUID assignedHandlerId, BigDecimal reserveAmount, BigDecimal approvedAmount,
                     String paymentReference, long eventSequence, Instant updatedAt) {
        this.status = status;
        this.assignedHandlerId = assignedHandlerId;
        this.reserveAmount = reserveAmount;
        this.approvedAmount = approvedAmount;
        this.paymentReference = paymentReference;
        this.eventSequence = eventSequence;
        this.updatedAt = updatedAt;
    }

    void updateDecision(DecisionOutcome outcome, BigDecimal amount, RejectionReason reason, String notes,
                        UUID decidedBy, Instant decidedAt) {
        this.decisionOutcome = outcome;
        this.decisionAmount = amount;
        this.decisionReason = reason;
        this.decisionNotes = notes;
        this.decidedBy = decidedBy;
        this.decidedAt = decidedAt;
    }

    void addStatusChange(StatusChangeEntity change) {
        change.attachTo(this);
        statusChanges.add(change);
    }

    void addInformationRequest(InformationRequestEntity request) {
        request.attachTo(this);
        informationRequests.add(request);
    }

    void addReserveMovement(ReserveMovementEntity movement) {
        movement.attachTo(this);
        reserveMovements.add(movement);
    }

    boolean isNew() {
        return version == null;
    }

    public UUID getId() { return id; }
    public Long getVersion() { return version; }
    public String getClaimNumber() { return claimNumber; }
    public UUID getPolicyId() { return policyId; }
    public String getPolicyNumber() { return policyNumber; }
    public UUID getClaimantId() { return claimantId; }
    public String getClaimantName() { return claimantName; }
    public ProductType getType() { return type; }
    public Market getMarket() { return market; }
    public String getCurrency() { return currency; }
    public LocalDate getIncidentDate() { return incidentDate; }
    public Instant getReportedAt() { return reportedAt; }
    public String getDescription() { return description; }
    public String getLocation() { return location; }
    public BigDecimal getEstimatedLoss() { return estimatedLoss; }
    public BigDecimal getMaximumPayable() { return maximumPayable; }
    public ClaimStatus getStatus() { return status; }
    public UUID getAssignedHandlerId() { return assignedHandlerId; }
    public BigDecimal getReserveAmount() { return reserveAmount; }
    public BigDecimal getApprovedAmount() { return approvedAmount; }
    public DecisionOutcome getDecisionOutcome() { return decisionOutcome; }
    public BigDecimal getDecisionAmount() { return decisionAmount; }
    public RejectionReason getDecisionReason() { return decisionReason; }
    public String getDecisionNotes() { return decisionNotes; }
    public UUID getDecidedBy() { return decidedBy; }
    public Instant getDecidedAt() { return decidedAt; }
    public String getPaymentReference() { return paymentReference; }
    public long getEventSequence() { return eventSequence; }
    public Instant getUpdatedAt() { return updatedAt; }
    public List<StatusChangeEntity> getStatusChanges() { return statusChanges; }
    public List<InformationRequestEntity> getInformationRequests() { return informationRequests; }
    public List<ReserveMovementEntity> getReserveMovements() { return reserveMovements; }
}
