package com.claimflow.claims.domain;

import com.claimflow.shared.domain.Actor;
import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.Money;
import com.claimflow.shared.domain.ProductType;
import com.claimflow.shared.domain.Role;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Builders for claims in each lifecycle state. 2026-12-01T02:00Z is 10:00 on 1 Dec in Singapore. */
public final class ClaimFixtures {

    public static final Instant NOW = Instant.parse("2026-12-01T02:00:00Z");
    public static final UUID CLAIMANT_ID = UUID.fromString("00000000-0000-0000-0000-00000000c001");
    public static final UUID OTHER_CLAIMANT_ID = UUID.fromString("00000000-0000-0000-0000-00000000c002");
    public static final UUID HANDLER_ID = UUID.fromString("00000000-0000-0000-0000-00000000a001");
    public static final UUID OTHER_HANDLER_ID = UUID.fromString("00000000-0000-0000-0000-00000000a002");
    public static final UUID MANAGER_ID = UUID.fromString("00000000-0000-0000-0000-00000000b001");
    public static final UUID POLICY_ID = UUID.fromString("00000000-0000-0000-0000-00000000d001");
    public static final UUID REQUEST_ID = UUID.fromString("00000000-0000-0000-0000-00000000e001");

    private ClaimFixtures() {
    }

    public static Actor claimant() {
        return new Actor(CLAIMANT_ID, Role.CLAIMANT, Market.SG);
    }

    public static Actor otherClaimant() {
        return new Actor(OTHER_CLAIMANT_ID, Role.CLAIMANT, Market.SG);
    }

    public static Actor handler() {
        return new Actor(HANDLER_ID, Role.HANDLER, Market.SG);
    }

    public static Actor otherHandler() {
        return new Actor(OTHER_HANDLER_ID, Role.HANDLER, Market.SG);
    }

    public static Actor handlerIn(Market market) {
        return new Actor(UUID.randomUUID(), Role.HANDLER, market);
    }

    public static Actor manager() {
        return new Actor(MANAGER_ID, Role.MANAGER, Market.SG);
    }

    public static Actor regionalManager() {
        return new Actor(UUID.randomUUID(), Role.MANAGER, null);
    }

    public static Money sgd(String amount) {
        return Money.of(amount, "SGD");
    }

    /** SG motor, sum insured 80,000 less 600 excess → max payable 79,400. */
    public static Cover cover() {
        return new Cover(POLICY_ID, "SG-MTR-0001", CLAIMANT_ID, "Tan Wei Ming", ProductType.MOTOR, Market.SG,
                sgd("80000"), sgd("600"), LocalDate.parse("2026-01-01"), LocalDate.parse("2026-12-31"), true);
    }

    public static IncidentReport report(String estimatedLoss) {
        return new IncidentReport(ProductType.MOTOR, LocalDate.parse("2026-11-28"),
                "Rear-ended at a traffic light", "Orchard Road", new BigDecimal(estimatedLoss));
    }

    public static Claim submitted() {
        return Claim.submit(UUID.randomUUID(), ClaimNumber.of(Market.SG, 2026, 123), cover(), claimant(),
                report("4500"), NOW);
    }

    public static Claim underReview() {
        Claim claim = submitted();
        claim.pickUp(handler(), NOW.plusSeconds(60));
        return claim;
    }

    public static Claim awaitingInformation() {
        Claim claim = underReview();
        claim.requestInformation(handler(), REQUEST_ID, "Please send photos", NOW.plusSeconds(120));
        return claim;
    }

    public static Claim approved() {
        Claim claim = underReview();
        claim.approve(handler(), new BigDecimal("4200"), "Verified", NOW.plusSeconds(180));
        return claim;
    }
}
