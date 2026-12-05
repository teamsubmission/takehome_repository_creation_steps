/**
 * <b>domain layer</b>: the business rules, in plain Java with no Spring, JPA or HTTP. {@code Claim} is
 * the main class: the state machine ({@code ClaimStatus}), who may act, money limits and the audit trail.
 * Everything here is unit-tested without a database ({@code ClaimTest}).
 */
package com.claimflow.claims.domain;
