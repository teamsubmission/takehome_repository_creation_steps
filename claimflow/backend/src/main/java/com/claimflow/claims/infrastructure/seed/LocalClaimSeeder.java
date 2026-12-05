package com.claimflow.claims.infrastructure.seed;

import com.claimflow.claims.application.port.ClaimRepository;
import com.claimflow.claims.domain.Claim;
import com.claimflow.claims.domain.Cover;
import com.claimflow.claims.domain.IncidentReport;
import com.claimflow.claims.domain.RejectionReason;
import com.claimflow.policy.application.PolicyDirectory;
import com.claimflow.policy.domain.Policy;
import com.claimflow.shared.domain.Actor;
import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.ProductType;
import com.claimflow.shared.domain.Role;
import com.claimflow.shared.security.dev.DevUserDirectory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Local-profile demo data: ~500 claims spread over 120 days, all six markets, both types, every
 * status. Generated through the domain (not SQL inserts) so each claim obeys the real invariants and
 * its events flow outbox → Kafka → projections exactly like production traffic. Deterministic seed.
 */
@Component
@ConditionalOnProperty(name = "claimflow.seed.claims.enabled", havingValue = "true")
class LocalClaimSeeder {

    private static final Logger log = LoggerFactory.getLogger(LocalClaimSeeder.class);
    private static final int BATCH = 25;

    private static final List<String> MOTOR = List.of(
            "Rear-ended at a traffic light; rear bumper and boot lid damaged.",
            "Side mirror and front door scraped by another vehicle in a car park.",
            "Windscreen cracked by debris thrown up on the expressway.",
            "Collision at a junction; front bumper, bonnet and headlamp damaged.",
            "Vehicle broken into overnight; rear window smashed and dashcam stolen.");
    private static final List<String> PROPERTY = List.of(
            "Burst pipe under the kitchen sink damaged flooring and cabinets.",
            "Storm damage to roof tiles; rainwater entering the main bedroom.",
            "Electrical fire in the living room; smoke damage to walls and furniture.",
            "Break-in through the rear door; laptop and television stolen.",
            "Flash flood damaged ground-floor furniture and appliances.");
    private static final Map<Market, List<String>> PLACES = Map.of(
            Market.SG, List.of("Orchard Road", "Tampines", "Jurong East", "Punggol"),
            Market.HK, List.of("Mong Kok", "Causeway Bay", "Sha Tin", "Tsuen Wan"),
            Market.AU, List.of("Parramatta, NSW", "Bondi, NSW", "Chatswood, NSW", "Melbourne CBD, VIC"),
            Market.MY, List.of("Petaling Jaya", "Bangsar", "Johor Bahru", "George Town"),
            Market.TH, List.of("Sukhumvit, Bangkok", "Chatuchak, Bangkok", "Chiang Mai", "Pattaya"),
            Market.ID, List.of("Kemang, Jakarta", "Menteng, Jakarta", "Bandung", "Surabaya"));
    private static final List<String> QUESTIONS = List.of(
            "Please upload photos of the damage and the repair quote.",
            "Please provide the police report number.",
            "Can you confirm the time of the incident and whether there were witnesses?");
    private static final List<String> ANSWERS = List.of(
            "Photos and the workshop quote have been emailed to the claims inbox.",
            "The police report number is PR-2026-48213.",
            "It happened at about 6pm; my neighbour saw it and can be contacted.");

    private final ClaimRepository claims;
    private final PolicyDirectory policies;
    private final DevUserDirectory users;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final int count;

    LocalClaimSeeder(ClaimRepository claims, PolicyDirectory policies, DevUserDirectory users, TransactionTemplate tx,
                     Clock clock, @Value("${claimflow.seed.claims.count:500}") int count) {
        this.claims = claims;
        this.policies = policies;
        this.users = users;
        this.tx = tx;
        this.clock = clock;
        this.count = count;
    }

    @EventListener(ApplicationReadyEvent.class)
    void seed() {
        if (claims.count() > 0) {
            log.info("Claims already present; skipping demo seed");
            return;
        }
        List<Policy> active = policies.activePolicies();
        Map<Market, List<Actor>> handlers = users.byRole(Role.HANDLER.name()).stream()
                .map(u -> new Actor(u.id(), Role.HANDLER, Market.valueOf(u.market())))
                .collect(Collectors.groupingBy(Actor::market));
        Random random = new Random(42);
        Instant now = clock.instant();
        for (int start = 0; start < count; start += BATCH) {
            int batchSize = Math.min(BATCH, count - start);
            tx.executeWithoutResult(status -> {
                for (int i = 0; i < batchSize; i++) {
                    Policy policy = active.get(random.nextInt(active.size()));
                    claims.save(generate(policy, handlers.get(policy.market()), random, now));
                }
            });
        }
        log.info("Seeded {} demo claims", count);
    }

    private Claim generate(Policy policy, List<Actor> marketHandlers, Random random, Instant now) {
        Market market = policy.market();
        Actor claimant = new Actor(policy.holderId(), Role.CLAIMANT, market);
        // Skew towards recent claims so the open queue looks like a real working week.
        Duration age = Duration.ofMinutes((long) (Math.pow(random.nextDouble(), 1.6) * 120 * 24 * 60));
        Instant reported = now.minus(age);
        LocalDate incident = LocalDate.ofInstant(reported, market.zone()).minusDays(random.nextInt(6));
        Cover cover = new Cover(policy.id(), policy.policyNumber(), policy.holderId(), policy.holderName(),
                policy.product(), market, policy.sumInsured(), policy.excess(), policy.effectiveFrom(),
                policy.expiresOn(), policy.isActive());
        double share = policy.product() == ProductType.MOTOR ? between(random, 0.03, 0.35) : between(random, 0.005, 0.06);
        BigDecimal estimate = cover.maximumPayable().amount().multiply(BigDecimal.valueOf(share))
                .setScale(0, RoundingMode.HALF_UP);
        List<String> texts = policy.product() == ProductType.MOTOR ? MOTOR : PROPERTY;
        List<String> places = PLACES.get(market);

        int year = LocalDate.ofInstant(reported, market.zone()).getYear();
        Claim claim = Claim.submit(UUID.randomUUID(), claims.nextClaimNumber(market, year), cover, claimant,
                new IncidentReport(policy.product(), incident, pick(random, texts), pick(random, places), estimate),
                reported);

        Instant t = reported;
        if (random.nextDouble() < 0.04) {
            t = t.plus(hours(random, 2, 48));
            if (!t.isAfter(now)) {
                claim.withdraw(claimant, "Resolved directly with the other party", t);
            }
            return claim;
        }
        if (random.nextDouble() < 0.07) {
            return claim; // never picked up: drives "unassigned" and SLA breach figures
        }
        Actor handler = pick(random, marketHandlers);
        if ((t = t.plus(hours(random, 2, 36))).isAfter(now)) {
            return claim;
        }
        claim.pickUp(handler, t);

        if (random.nextDouble() < 0.4) {
            if ((t = t.plus(hours(random, 6, 48))).isAfter(now)) {
                return claim;
            }
            BigDecimal revised = claim.getReserve().amount().multiply(BigDecimal.valueOf(between(random, 0.8, 1.25)))
                    .min(claim.getMaximumPayable().amount()).setScale(0, RoundingMode.HALF_UP);
            claim.changeReserve(handler, revised, "Assessor estimate received", t);
        }
        if (random.nextDouble() < 0.35) {
            if ((t = t.plus(hours(random, 12, 72))).isAfter(now)) {
                return claim;
            }
            UUID requestId = UUID.randomUUID();
            int which = random.nextInt(QUESTIONS.size());
            claim.requestInformation(handler, requestId, QUESTIONS.get(which), t);
            if ((t = t.plus(hours(random, 12, 120))).isAfter(now)) {
                return claim;
            }
            claim.provideInformation(claimant, requestId, ANSWERS.get(which), t);
        }
        if ((t = t.plus(hours(random, 24, 220))).isAfter(now)) {
            return claim;
        }
        if (random.nextDouble() < 0.78) {
            BigDecimal amount = claim.getReserve().amount().multiply(BigDecimal.valueOf(between(random, 0.85, 1.0)))
                    .max(BigDecimal.ONE).setScale(0, RoundingMode.HALF_UP);
            claim.approve(handler, amount, "Assessed and verified", t);
            if (!(t = t.plus(hours(random, 24, 144))).isAfter(now)) {
                claim.settle(handler, "PAY-" + Math.abs(random.nextInt(900_000) + 100_000), t);
            }
        } else {
            RejectionReason[] reasons = RejectionReason.values();
            claim.reject(handler, reasons[random.nextInt(reasons.length)], "Not payable under policy terms", t);
        }
        return claim;
    }

    private static Duration hours(Random random, int min, int max) {
        return Duration.ofMinutes((min + random.nextInt(max - min + 1)) * 60L + random.nextInt(60));
    }

    private static double between(Random random, double min, double max) {
        return min + random.nextDouble() * (max - min);
    }

    private static <T> T pick(Random random, List<T> items) {
        return items.get(random.nextInt(items.size()));
    }
}
