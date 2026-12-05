package com.claimflow.shared.domain;

/** A business rule was violated (maps to 422). */
public class DomainRuleViolationException extends DomainException {

    public DomainRuleViolationException(String code, String message) {
        super(code, message);
    }
}
