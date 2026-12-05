package com.claimflow.claims.domain;

import com.claimflow.shared.domain.Market;

import java.util.Objects;
import java.util.regex.Pattern;

/** Human-readable claim reference, e.g. {@code CLM-SG-2026-000123}. */
public record ClaimNumber(String value) {

    private static final Pattern FORMAT = Pattern.compile("^CLM-(SG|HK|AU|MY|TH|ID)-\\d{4}-\\d{6}$");

    public ClaimNumber {
        Objects.requireNonNull(value, "value");
        if (!FORMAT.matcher(value).matches()) {
            throw new IllegalArgumentException("Malformed claim number: " + value);
        }
    }

    public static ClaimNumber of(Market market, int year, long sequence) {
        if (sequence < 1 || sequence > 999_999) {
            throw new IllegalArgumentException("Claim sequence out of range: " + sequence);
        }
        return new ClaimNumber(String.format("CLM-%s-%04d-%06d", market.name(), year, sequence));
    }
}
