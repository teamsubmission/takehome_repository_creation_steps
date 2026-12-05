package com.claimflow.policy.infrastructure;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface PolicyJpaRepository extends JpaRepository<PolicyEntity, UUID> {

    @EntityGraph(attributePaths = "holder")
    Optional<PolicyEntity> findByPolicyNumber(String policyNumber);

    @EntityGraph(attributePaths = "holder")
    List<PolicyEntity> findByHolderIdOrderByPolicyNumber(UUID holderId);

    @EntityGraph(attributePaths = "holder")
    List<PolicyEntity> findByStatusOrderByPolicyNumber(String status);
}
