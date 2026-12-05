package com.claimflow.policy.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

/** Personal data: never logged. Email/phone are held for notification delivery only. */
@Entity
@Table(name = "policy_holder")
class PolicyHolderEntity {

    @Id
    private UUID id;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    protected PolicyHolderEntity() {
    }

    UUID getId() {
        return id;
    }

    String getFullName() {
        return fullName;
    }
}
