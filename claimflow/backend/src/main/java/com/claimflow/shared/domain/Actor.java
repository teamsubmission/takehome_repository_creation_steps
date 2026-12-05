package com.claimflow.shared.domain;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * The logged-in user doing something: their id, their role, and the market they work in.
 * Built from the JWT by {@code CurrentActor}; passed into every domain method so rules like
 * "only the assigned handler" can be checked.
 * {@code market} is null only for a regional (all-APAC) manager.
 */
public record Actor(UUID id, Role role, Market market) {

    /** Used for system-initiated changes such as the initial formula reserve. */
    public static final UUID SYSTEM_ID = new UUID(0L, 0L);

    public Actor {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(role, "role");
        if (market == null && role != Role.MANAGER) {
            throw new IllegalArgumentException("Only managers may have a regional (null) market scope");
        }
    }

    public boolean is(Role expected) {
        return role == expected;
    }

    public boolean isStaff() {
        return role == Role.HANDLER || role == Role.MANAGER;
    }

    public Optional<Market> marketScope() {
        return Optional.ofNullable(market);
    }

    public boolean covers(Market claimMarket) {
        return market == null || market == claimMarket;
    }
}
