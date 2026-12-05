package com.claimflow.claims.domain;

import com.claimflow.shared.domain.DomainConflictException;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** A question from the handler to the claimant. Entity within the Claim aggregate. */
public final class InformationRequest {

    public enum Status { OPEN, ANSWERED }

    private final UUID id;
    private final String question;
    private final UUID requestedBy;
    private final Instant requestedAt;
    private String response;
    private Instant respondedAt;
    private Status status;

    InformationRequest(UUID id, String question, UUID requestedBy, Instant requestedAt) {
        this(id, question, requestedBy, requestedAt, null, null, Status.OPEN);
    }

    public InformationRequest(UUID id, String question, UUID requestedBy, Instant requestedAt,
                              String response, Instant respondedAt, Status status) {
        this.id = Objects.requireNonNull(id, "id");
        this.question = Objects.requireNonNull(question, "question");
        this.requestedBy = Objects.requireNonNull(requestedBy, "requestedBy");
        this.requestedAt = Objects.requireNonNull(requestedAt, "requestedAt");
        this.response = response;
        this.respondedAt = respondedAt;
        this.status = Objects.requireNonNull(status, "status");
    }

    void answer(String answer, Instant at) {
        if (status != Status.OPEN) {
            throw new DomainConflictException("INFORMATION_REQUEST_NOT_OPEN",
                    "Information request " + id + " has already been answered");
        }
        this.response = answer;
        this.respondedAt = at;
        this.status = Status.ANSWERED;
    }

    public boolean isOpen() {
        return status == Status.OPEN;
    }

    public UUID getId() {
        return id;
    }

    public String getQuestion() {
        return question;
    }

    public UUID getRequestedBy() {
        return requestedBy;
    }

    public Instant getRequestedAt() {
        return requestedAt;
    }

    public String getResponse() {
        return response;
    }

    public Instant getRespondedAt() {
        return respondedAt;
    }

    public Status getStatus() {
        return status;
    }
}
