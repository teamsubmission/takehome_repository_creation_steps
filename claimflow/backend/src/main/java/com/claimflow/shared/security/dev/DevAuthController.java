package com.claimflow.shared.security.dev;

import com.claimflow.contract.api.DevAuthApi;
import com.claimflow.contract.model.DevTokenRequest;
import com.claimflow.contract.model.Market;
import com.claimflow.contract.model.Role;
import com.claimflow.contract.model.TokenResponse;
import com.claimflow.shared.domain.ResourceNotFoundException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Local-profile token issuer so the system can be demoed without an IdP. Never enabled in production. */
@RestController
@ConditionalOnProperty(name = "claimflow.security.dev-tokens.enabled", havingValue = "true")
public class DevAuthController implements DevAuthApi {

    private final DevUserDirectory users;
    private final DevTokenIssuer issuer;

    public DevAuthController(DevUserDirectory users, DevTokenIssuer issuer) {
        this.users = users;
        this.issuer = issuer;
    }

    @Override
    public ResponseEntity<List<com.claimflow.contract.model.DevUser>> listDevUsers() {
        return ResponseEntity.ok(users.all().stream().map(DevAuthController::toDto).toList());
    }

    @Override
    public ResponseEntity<TokenResponse> issueDevToken(DevTokenRequest request) {
        DevUser user = users.find(request.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "No demo user " + request.getUserId()));
        return ResponseEntity.ok(new TokenResponse(issuer.issue(user), "Bearer", issuer.ttl().toSeconds(), toDto(user)));
    }

    private static com.claimflow.contract.model.DevUser toDto(DevUser u) {
        com.claimflow.contract.model.DevUser dto = new com.claimflow.contract.model.DevUser(u.id(), u.name(), Role.valueOf(u.role()));
        dto.setMarket(u.market() == null ? null : Market.valueOf(u.market()));
        dto.setDescription(u.description());
        return dto;
    }
}
