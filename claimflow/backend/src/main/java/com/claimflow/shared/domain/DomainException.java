package com.claimflow.shared.domain;

/**
 * Base for all expected, business-meaningful failures. Each carries a stable machine-readable
 * {@code code} surfaced to clients in RFC 9457 problem details. The web layer maps the subtype
 * to an HTTP status; the domain never knows about HTTP.
 */
public abstract class DomainException extends RuntimeException {

    private final String code;

    protected DomainException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
