package com.claimflow.claims.domain;

import com.claimflow.shared.domain.ProductType;

import java.math.BigDecimal;
import java.time.LocalDate;

/** What the claimant tells us at first notice of loss. Estimated loss is in the policy currency. */
public record IncidentReport(ProductType type, LocalDate incidentDate, String description, String location,
                             BigDecimal estimatedLoss) {
}
