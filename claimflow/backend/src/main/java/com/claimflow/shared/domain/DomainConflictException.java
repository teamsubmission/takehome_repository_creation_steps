package com.claimflow.shared.domain;

/** The request conflicts with the current state, e.g. an illegal lifecycle transition (maps to 409). */
public class DomainConflictException extends DomainException {

    public DomainConflictException(String code, String message) {
        super(code, message);
    }
}
