package com.claimflow.claims.api;

import com.claimflow.shared.domain.Actor;

import java.time.Instant;

/** Per-request context the mapper needs: who is looking (allowed actions) and when (age). */
public record ClaimViewContext(Actor actor, Instant now) {
}
