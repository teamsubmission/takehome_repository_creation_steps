package com.claimflow.shared.domain;

/** The resource does not exist or is not visible to the actor (maps to 404). */
public class ResourceNotFoundException extends DomainException {

    public ResourceNotFoundException(String code, String message) {
        super(code, message);
    }
}
