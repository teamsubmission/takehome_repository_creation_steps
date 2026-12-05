package com.claimflow.policy.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "policy")
class PolicyEntity {

    @Id
    private UUID id;

    @Column(name = "policy_number", nullable = false, unique = true)
    private String policyNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "holder_id", nullable = false)
    private PolicyHolderEntity holder;

    @Column(nullable = false)
    private String product;

    @Column(nullable = false)
    private String market;

    @Column(nullable = false)
    private String currency;

    @Column(name = "sum_insured", nullable = false)
    private BigDecimal sumInsured;

    @Column(nullable = false)
    private BigDecimal excess;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "expires_on", nullable = false)
    private LocalDate expiresOn;

    @Column(nullable = false)
    private String status;

    protected PolicyEntity() {
    }

    UUID getId() {
        return id;
    }

    String getPolicyNumber() {
        return policyNumber;
    }

    PolicyHolderEntity getHolder() {
        return holder;
    }

    String getProduct() {
        return product;
    }

    String getMarket() {
        return market;
    }

    String getCurrency() {
        return currency;
    }

    BigDecimal getSumInsured() {
        return sumInsured;
    }

    BigDecimal getExcess() {
        return excess;
    }

    LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }

    LocalDate getExpiresOn() {
        return expiresOn;
    }

    String getStatus() {
        return status;
    }
}
