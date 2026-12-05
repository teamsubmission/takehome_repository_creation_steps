/**
 * JPA entities (one per table) and repositories. {@code ClaimEntityMapper} copies between the
 * domain {@code Claim} and {@code ClaimEntity}. {@code JpaClaimRepository.save} also writes the claim's events to
 * the outbox in the same transaction.
 */
package com.claimflow.claims.infrastructure.persistence;
