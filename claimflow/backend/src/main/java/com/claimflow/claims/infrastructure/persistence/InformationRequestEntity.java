package com.claimflow.claims.infrastructure.persistence;

import com.claimflow.claims.domain.InformationRequest;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "claim_information_request")
public class InformationRequestEntity {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "claim_id", nullable = false, updatable = false)
    private ClaimEntity claim;

    @Column(nullable = false, updatable = false)
    private String question;

    @Column(name = "requested_by", nullable = false, updatable = false)
    private UUID requestedBy;

    @Column(name = "requested_at", nullable = false, updatable = false)
    private Instant requestedAt;

    private String response;

    @Column(name = "responded_at")
    private Instant respondedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private InformationRequest.Status status;

    protected InformationRequestEntity() {
    }

    InformationRequestEntity(UUID id, String question, UUID requestedBy, Instant requestedAt) {
        this.id = id;
        this.question = question;
        this.requestedBy = requestedBy;
        this.requestedAt = requestedAt;
    }

    void attachTo(ClaimEntity owner) {
        this.claim = owner;
    }

    void update(String response, Instant respondedAt, InformationRequest.Status status) {
        this.response = response;
        this.respondedAt = respondedAt;
        this.status = status;
    }

    public UUID getId() { return id; }
    public String getQuestion() { return question; }
    public UUID getRequestedBy() { return requestedBy; }
    public Instant getRequestedAt() { return requestedAt; }
    public String getResponse() { return response; }
    public Instant getRespondedAt() { return respondedAt; }
    public InformationRequest.Status getStatus() { return status; }
}
