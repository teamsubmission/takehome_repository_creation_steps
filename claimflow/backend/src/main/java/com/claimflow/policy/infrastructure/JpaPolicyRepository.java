package com.claimflow.policy.infrastructure;

import com.claimflow.policy.application.PolicyRepository;
import com.claimflow.policy.domain.Policy;
import com.claimflow.policy.domain.PolicyStatus;
import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.Money;
import com.claimflow.shared.domain.ProductType;
import org.springframework.stereotype.Repository;

import java.util.Currency;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
class JpaPolicyRepository implements PolicyRepository {

    private final PolicyJpaRepository jpa;

    JpaPolicyRepository(PolicyJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Policy> findByPolicyNumber(String policyNumber) {
        return jpa.findByPolicyNumber(policyNumber).map(JpaPolicyRepository::toDomain);
    }

    @Override
    public List<Policy> findByHolder(UUID holderId) {
        return jpa.findByHolderIdOrderByPolicyNumber(holderId).stream().map(JpaPolicyRepository::toDomain).toList();
    }

    @Override
    public List<Policy> findAllActive() {
        return jpa.findByStatusOrderByPolicyNumber(PolicyStatus.ACTIVE.name()).stream()
                .map(JpaPolicyRepository::toDomain).toList();
    }

    private static Policy toDomain(PolicyEntity e) {
        Currency currency = Currency.getInstance(e.getCurrency());
        return new Policy(e.getId(), e.getPolicyNumber(), e.getHolder().getId(), e.getHolder().getFullName(),
                ProductType.valueOf(e.getProduct()), Market.valueOf(e.getMarket()),
                Money.of(e.getSumInsured(), currency), Money.of(e.getExcess(), currency),
                e.getEffectiveFrom(), e.getExpiresOn(), PolicyStatus.valueOf(e.getStatus()));
    }
}
