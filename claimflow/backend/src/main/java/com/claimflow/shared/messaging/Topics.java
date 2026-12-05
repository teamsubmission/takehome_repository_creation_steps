package com.claimflow.shared.messaging;

public final class Topics {

    /** Claim lifecycle events, key = claimId so all events for one claim land on one partition, in order. */
    public static final String CLAIM_EVENTS = "claims.claim-events.v1";
    public static final String CLAIM_EVENTS_DLT = CLAIM_EVENTS + ".DLT";

    public static final String HEADER_CORRELATION_ID = "correlationId";
    public static final String HEADER_EVENT_TYPE = "eventType";
    public static final String HEADER_EVENT_ID = "eventId";

    private Topics() {
    }
}
