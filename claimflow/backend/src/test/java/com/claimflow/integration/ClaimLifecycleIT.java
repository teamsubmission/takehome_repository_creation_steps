package com.claimflow.integration;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Submit → pick up → request info → respond → reserve → approve → settle, entirely over REST. */
class ClaimLifecycleIT extends IntegrationTest {

    static final String CLAIMANT = "Tan Wei Ming";
    static final String HANDLER = "Daniel Ong";
    static final String OTHER_HANDLER = "Farah Ismail";

    @Test
    void endToEndClaimLifecycle() {
        String policy = policyOf(CLAIMANT, "MOTOR");
        Map<String, Object> body = newClaim(policy, "4500");
        String key = UUID.randomUUID().toString();

        ResponseEntity<JsonNode> created = call(HttpMethod.POST, "/api/v1/claims", CLAIMANT, body,
                Map.of("Idempotency-Key", key));
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String id = created.getBody().path("id").asText();
        assertThat(created.getHeaders().getLocation()).hasToString("/api/v1/claims/" + id);
        assertThat(created.getBody().path("claimNumber").asText()).matches("CLM-SG-\\d{4}-\\d{6}");
        assertThat(created.getBody().path("reserve").path("amount").decimalValue()).isEqualByComparingTo("4500");

        // Retry with the same key: same claim, nothing new created.
        ResponseEntity<JsonNode> replay = call(HttpMethod.POST, "/api/v1/claims", CLAIMANT, body,
                Map.of("Idempotency-Key", key));
        assertThat(replay.getBody().path("id").asText()).isEqualTo(id);
        assertThat(replay.getHeaders().getFirst("Idempotent-Replayed")).isEqualTo("true");
        // Same key, different body: rejected.
        ResponseEntity<JsonNode> reused = call(HttpMethod.POST, "/api/v1/claims", CLAIMANT, newClaim(policy, "9999"),
                Map.of("Idempotency-Key", key));
        assertThat(reused.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(reused.getBody().path("code").asText()).isEqualTo("IDEMPOTENCY_KEY_REUSED");

        String claimPath = "/api/v1/claims/" + id;
        assertThat(call(HttpMethod.POST, claimPath + "/assignment", HANDLER, null).getStatusCode()).isEqualTo(HttpStatus.OK);

        // Another handler can see it but cannot act on it.
        ResponseEntity<JsonNode> notAssigned = call(HttpMethod.POST, claimPath + "/decision", OTHER_HANDLER,
                Map.of("outcome", "APPROVED", "amount", 100));
        assertThat(notAssigned.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(notAssigned.getBody().path("code").asText()).isEqualTo("NOT_ASSIGNED_HANDLER");

        ResponseEntity<JsonNode> request = call(HttpMethod.POST, claimPath + "/information-requests", HANDLER,
                Map.of("question", "Please upload photos of the damage"));
        assertThat(request.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String requestId = request.getBody().path("id").asText();

        JsonNode claimantView = call(HttpMethod.GET, claimPath, CLAIMANT, null).getBody();
        assertThat(claimantView.path("status").asText()).isEqualTo("AWAITING_INFORMATION");
        assertThat(claimantView.path("allowedActions").toString()).contains("RESPOND");

        assertThat(call(HttpMethod.POST, claimPath + "/information-requests/" + requestId + "/response", CLAIMANT,
                Map.of("response", "Photos uploaded to the portal")).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(call(HttpMethod.PUT, claimPath + "/reserve", HANDLER,
                Map.of("amount", 5200, "reason", "Workshop quote")).getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> tooMuch = call(HttpMethod.POST, claimPath + "/decision", HANDLER,
                Map.of("outcome", "APPROVED", "amount", 79_400.01));
        assertThat(tooMuch.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(tooMuch.getBody().path("code").asText()).isEqualTo("AMOUNT_EXCEEDS_COVER");

        assertThat(call(HttpMethod.POST, claimPath + "/decision", HANDLER,
                Map.of("outcome", "APPROVED", "amount", 5000, "notes", "Quote verified")).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        ResponseEntity<JsonNode> settled = call(HttpMethod.POST, claimPath + "/settlement", HANDLER,
                Map.of("paymentReference", "PAY-IT-1"));
        assertThat(settled.getStatusCode()).isEqualTo(HttpStatus.OK);

        JsonNode detail = settled.getBody();
        assertThat(detail.path("status").asText()).isEqualTo("SETTLED");
        assertThat(detail.path("timeline")).hasSize(6);
        assertThat(detail.path("reserveHistory")).hasSize(4);
        assertThat(detail.path("reserve").path("amount").decimalValue()).isZero();
        assertThat(detail.path("decision").path("amount").path("amount").decimalValue()).isEqualByComparingTo("5000");

        // Settling twice is an illegal transition.
        ResponseEntity<JsonNode> again = call(HttpMethod.POST, claimPath + "/settlement", HANDLER, Map.of());
        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(again.getBody().path("code").asText()).isEqualTo("CLAIM_ILLEGAL_TRANSITION");

        // Asynchronous side: outbox drained, projection folded, claimant notified.
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            assertThat(jdbc.queryForObject("select count(*) from outbox_event where aggregate_id = ?::uuid and published_at is null",
                    Integer.class, id)).isZero();
            assertThat(jdbc.queryForObject("select stage from claim_projection where claim_id = ?::uuid", String.class, id))
                    .isEqualTo("SETTLED");
            assertThat(jdbc.queryForObject("select count(*) from notification where claim_id = ?::uuid", Integer.class, id))
                    .isEqualTo(5); // submitted, assigned, info requested, approved, settled
        });
        JsonNode feed = call(HttpMethod.GET, "/api/v1/notifications/mine", CLAIMANT, null).getBody();
        assertThat(feed.toString()).contains("has been approved for SGD 5,000.00");
    }

    @Test
    void claimantsCannotSeeEachOthersClaimsAndHandlersCannotSeeOtherMarkets() {
        String id = submit(CLAIMANT, newClaim(policyOf(CLAIMANT, "MOTOR"), "1200")).getBody().path("id").asText();

        assertThat(call(HttpMethod.GET, "/api/v1/claims/" + id, "Chloe Lim", null).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(call(HttpMethod.GET, "/api/v1/claims/" + id, "Kelvin Ho", null).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(call(HttpMethod.GET, "/api/v1/claims/" + id, "Grace Teo", null).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(call(HttpMethod.GET, "/api/v1/claims/" + id, "Catherine Yeo", null).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(call(HttpMethod.GET, "/api/v1/claims?market=HK", HANDLER, null).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void firstNoticeOfLossRejectsLapsedPolicyAndWrongProduct() {
        ResponseEntity<JsonNode> lapsed = submit(CLAIMANT, newClaim("SG-MTR-0901", "100"));
        assertThat(lapsed.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(lapsed.getBody().path("code").asText()).isEqualTo("POLICY_NOT_ACTIVE");

        Map<String, Object> property = new java.util.HashMap<>(newClaim(policyOf(CLAIMANT, "MOTOR"), "100"));
        property.put("type", "PROPERTY");
        ResponseEntity<JsonNode> mismatch = submit(CLAIMANT, property);
        assertThat(mismatch.getBody().path("code").asText()).isEqualTo("PRODUCT_MISMATCH");

        ResponseEntity<JsonNode> notMine = submit("Chloe Lim", newClaim(policyOf(CLAIMANT, "MOTOR"), "100"));
        assertThat(notMine.getBody().path("code").asText()).isEqualTo("POLICY_NOT_FOUND");
    }
}
