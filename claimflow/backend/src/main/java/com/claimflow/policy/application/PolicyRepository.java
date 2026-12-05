package com.claimflow.policy.application;

import com.claimflow.policy.domain.Policy;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Outbound port: where policies are read from. */
public interface PolicyRepository {

    Optional<Policy> findByPolicyNumber(String policyNumber);

    List<Policy> findByHolder(UUID holderId);

    List<Policy> findAllActive();
}
