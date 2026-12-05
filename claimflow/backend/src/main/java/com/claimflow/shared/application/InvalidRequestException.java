package com.claimflow.shared.application;

/** A request parameter is syntactically valid but semantically unusable (maps to 400). */
public class InvalidRequestException extends RuntimeException {

    private final String field;

    public InvalidRequestException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String field() {
        return field;
    }
}
