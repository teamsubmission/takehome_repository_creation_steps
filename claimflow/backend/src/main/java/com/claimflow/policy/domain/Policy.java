package com.claimflow.policy.domain;

import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.Money;
import com.claimflow.shared.domain.ProductType;

import java.time.LocalDate;
import java.util.UUID;

/** Read-only policy reference data, seeded. Owned by the policy administration system in reality. */
public record Policy(UUID id, String policyNumber, UUID holderId, String holderName, ProductType product,
                     Market market, Money sumInsured, Money excess, LocalDate effectiveFrom, LocalDate expiresOn,
                     PolicyStatus status) {

    public boolean isActive() {
        return status == PolicyStatus.ACTIVE;
    }
}
