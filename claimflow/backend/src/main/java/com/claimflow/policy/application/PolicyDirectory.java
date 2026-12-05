package com.claimflow.policy.application;

import com.claimflow.policy.domain.Policy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The policy module's public API. Other modules (claims) call this; they never touch policy
 * persistence. Swapping this for an HTTP client to a real policy admin system is a local change.
 */
@Service
@Transactional(readOnly = true)
public class PolicyDirectory {

    private final PolicyRepository policies;

    public PolicyDirectory(PolicyRepository policies) {
        this.policies = policies;
    }

    public Optional<Policy> findByPolicyNumber(String policyNumber) {
        return policies.findByPolicyNumber(policyNumber);
    }

    public List<Policy> policiesHeldBy(UUID holderId) {
        return policies.findByHolder(holderId);
    }

    public List<Policy> activePolicies() {
        return policies.findAllActive();
    }
}
