package com.claimflow.shared.messaging;

/** A message that can never be processed (unknown type, malformed). Not retried: sent straight to the DLT. */
public class UnreadableEventException extends RuntimeException {

    public UnreadableEventException(String message, Throwable cause) {
        super(message, cause);
    }
}
