package com.claimflow.claims.application;

import com.claimflow.shared.domain.Actor;
import com.claimflow.shared.domain.ProductType;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;

public record SubmitClaimCommand(Actor actor, String idempotencyKey, String policyNumber, ProductType type,
                                 LocalDate incidentDate, String description, String location,
                                 BigDecimal estimatedLoss) {

    /** Stable hash of the business content, used to detect an Idempotency-Key reused for a different request. */
    public String fingerprint() {
        String canonical = String.join("|", policyNumber, type.name(), incidentDate.toString(), description,
                location, estimatedLoss.stripTrailingZeros().toPlainString());
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is mandatory on every JVM", e);
        }
    }
}
