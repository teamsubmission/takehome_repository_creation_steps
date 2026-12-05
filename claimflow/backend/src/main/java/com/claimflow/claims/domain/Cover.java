package com.claimflow.claims.domain;

import com.claimflow.shared.domain.DomainRuleViolationException;
import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.Money;
import com.claimflow.shared.domain.ProductType;

import java.time.LocalDate;
import java.util.Currency;
import java.util.UUID;

/**
 * The claims module's view of the policy at first notice of loss. A snapshot, deliberately:
 * the claim is assessed against the cover as it stood, not as the policy is later amended.
 */
public record Cover(UUID policyId, String policyNumber, UUID holderId, String holderName, ProductType product,
                    Market market, Money sumInsured, Money excess, LocalDate effectiveFrom, LocalDate expiresOn,
                    boolean active) {

    public Currency currency() {
        return sumInsured.currency();
    }

    /** Most the insurer can pay on a single claim: sum insured less excess, never negative. */
    public Money maximumPayable() {
        Money payable = sumInsured.minus(excess);
        return payable.isNegative() ? Money.zero(currency()) : payable;
    }

    void assertCovers(ProductType claimType, LocalDate incidentDate) {
        if (product != claimType) {
            throw new DomainRuleViolationException("PRODUCT_MISMATCH",
                    "Policy " + policyNumber + " is a " + product + " policy and cannot cover a " + claimType + " claim");
        }
        boolean inForce = active && !incidentDate.isBefore(effectiveFrom) && !incidentDate.isAfter(expiresOn);
        if (!inForce) {
            throw new DomainRuleViolationException("POLICY_NOT_ACTIVE",
                    "Policy " + policyNumber + " was not active on " + incidentDate);
        }
    }
}
