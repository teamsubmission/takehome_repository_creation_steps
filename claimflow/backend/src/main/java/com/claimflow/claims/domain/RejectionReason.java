package com.claimflow.claims.domain;

/** Controlled vocabulary so rejections can be reported on and audited consistently. */
public enum RejectionReason {
    NOT_COVERED,
    POLICY_EXCLUSION,
    INSUFFICIENT_EVIDENCE,
    LATE_NOTIFICATION,
    DUPLICATE_CLAIM,
    FRAUD_SUSPECTED,
    OTHER
}
