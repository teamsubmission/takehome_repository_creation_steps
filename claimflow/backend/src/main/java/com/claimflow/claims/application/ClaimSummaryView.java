package com.claimflow.claims.application;

import com.claimflow.claims.domain.ClaimStatus;
import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.Money;
import com.claimflow.shared.domain.ProductType;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record ClaimSummaryView(UUID id, String claimNumber, String policyNumber, String claimantName,
                               ProductType type, Market market, ClaimStatus status, LocalDate incidentDate,
                               Instant reportedAt, UUID assignedHandlerId, Money reserve) {
}
