package com.claimflow.claims.domain;

/** Actions an actor may take on a claim right now; drives the UI without duplicating rules there. */
public enum ClaimAction {
    WITHDRAW,
    RESPOND,
    PICK_UP,
    REQUEST_INFORMATION,
    CHANGE_RESERVE,
    DECIDE,
    SETTLE
}
