package com.claimflow.shared.domain;

/** The actor is authenticated but may not perform this action (maps to 403). */
public class ActionForbiddenException extends DomainException {

    public ActionForbiddenException(String code, String message) {
        super(code, message);
    }
}
