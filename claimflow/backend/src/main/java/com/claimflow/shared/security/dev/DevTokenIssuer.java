package com.claimflow.shared.security.dev;

import com.claimflow.shared.security.CurrentActor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Component
@ConditionalOnProperty(name = "claimflow.security.dev-tokens.enabled", havingValue = "true")
public class DevTokenIssuer {

    private final JwtEncoder encoder;
    private final Clock clock;
    private final Duration ttl;

    public DevTokenIssuer(JwtEncoder encoder, Clock clock,
                          @Value("${claimflow.security.dev-tokens.ttl:8h}") Duration ttl) {
        this.encoder = encoder;
        this.clock = clock;
        this.ttl = ttl;
    }

    public String issue(DevUser user) {
        Instant now = clock.instant();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer("claimflow-dev")
                .subject(user.id().toString())
                .issuedAt(now)
                .expiresAt(now.plus(ttl))
                .claim(CurrentActor.ROLES_CLAIM, List.of(user.role()))
                .claim(CurrentActor.NAME_CLAIM, user.name());
        if (user.market() != null) {
            claims.claim(CurrentActor.MARKET_CLAIM, user.market());
        }
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId("claimflow-dev").build();
        return encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
    }

    public Duration ttl() {
        return ttl;
    }
}
