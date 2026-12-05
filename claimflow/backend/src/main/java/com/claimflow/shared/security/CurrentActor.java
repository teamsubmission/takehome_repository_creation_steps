package com.claimflow.shared.security;

import com.claimflow.shared.domain.Actor;
import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.Role;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * "Who is calling?" Turns the already-validated JWT of the current request into an {@link Actor}
 * (id + role + market), the plain object the domain rules use.
 *
 * <p>Controllers call {@code currentActor.get()} first thing. The domain never sees the JWT or Spring
 * Security, only the {@code Actor}, which keeps it easy to unit test.
 *
 * <p>Token claims used: {@code sub} (user id), {@code roles} (exactly one of CLAIMANT/HANDLER/MANAGER),
 * {@code market} (e.g. "SG"; missing means a regional manager who covers all markets).
 */
@Component
public class CurrentActor {

    public static final String ROLES_CLAIM = "roles";
    public static final String MARKET_CLAIM = "market";
    public static final String NAME_CLAIM = "name";

    public Actor get() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Jwt jwt)) {
            throw new AuthenticationCredentialsNotFoundException("No authenticated user");
        }
        return fromJwt(jwt);
    }

    public static Actor fromJwt(Jwt jwt) {
        List<String> roles = jwt.getClaimAsStringList(ROLES_CLAIM);
        if (roles == null || roles.size() != 1) {
            throw new AuthenticationCredentialsNotFoundException("Token must carry exactly one role");
        }
        String market = jwt.getClaimAsString(MARKET_CLAIM);
        return new Actor(UUID.fromString(jwt.getSubject()), Role.valueOf(roles.get(0)),
                market == null ? null : Market.valueOf(market));
    }
}
