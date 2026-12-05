package com.claimflow.claims.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "claim_reserve_movement")
public class ReserveMovementEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "claim_id", nullable = false, updatable = false)
    private ClaimEntity claim;

    @Column(name = "previous_amount", nullable = false, updatable = false)
    private BigDecimal previousAmount;

    @Column(name = "new_amount", nullable = false, updatable = false)
    private BigDecimal newAmount;

    @Column(nullable = false, updatable = false)
    private String currency;

    @Column(nullable = false, updatable = false)
    private String reason;

    @Column(name = "actor_id", nullable = false, updatable = false)
    private UUID actorId;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    protected ReserveMovementEntity() {
    }

    ReserveMovementEntity(BigDecimal previousAmount, BigDecimal newAmount, String currency, String reason,
                          UUID actorId, Instant occurredAt) {
        this.previousAmount = previousAmount;
        this.newAmount = newAmount;
        this.currency = currency;
        this.reason = reason;
        this.actorId = actorId;
        this.occurredAt = occurredAt;
    }

    void attachTo(ClaimEntity owner) {
        this.claim = owner;
    }

    public BigDecimal getPreviousAmount() { return previousAmount; }
    public BigDecimal getNewAmount() { return newAmount; }
    public String getCurrency() { return currency; }
    public String getReason() { return reason; }
    public UUID getActorId() { return actorId; }
    public Instant getOccurredAt() { return occurredAt; }
}
