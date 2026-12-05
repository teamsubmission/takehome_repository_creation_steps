package com.claimflow.claims.application;

import com.claimflow.claims.domain.DecisionOutcome;
import com.claimflow.claims.domain.RejectionReason;

import java.math.BigDecimal;

public record DecideClaimCommand(DecisionOutcome outcome, BigDecimal amount, RejectionReason reason, String notes) {
}
