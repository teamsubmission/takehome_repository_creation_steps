package com.claimflow.shared.security.dev;

import java.util.UUID;

public record DevUser(UUID id, String name, String role, String market, String description) {
}
