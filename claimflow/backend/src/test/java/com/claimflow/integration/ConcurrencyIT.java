package com.claimflow.integration;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;

class ConcurrencyIT extends IntegrationTest {

    @Test
    void twoHandlersRacingToPickUpTheSameClaimOneWinsOneGets409() throws Exception {
        String id = submit("Tan Wei Ming", newClaim(policyOf("Tan Wei Ming", "MOTOR"), "800"))
                .getBody().path("id").asText();
        // Warm the token cache so both requests leave at the same moment.
        tokenFor("Daniel Ong");
        tokenFor("Farah Ismail");

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<CompletableFuture<ResponseEntity<JsonNode>>> attempts = List.of("Daniel Ong", "Farah Ismail").stream()
                    .map(handler -> CompletableFuture.supplyAsync(() -> {
                        try {
                            start.await();
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        return call(HttpMethod.POST, "/api/v1/claims/" + id + "/assignment", handler, null);
                    }, pool))
                    .toList();
            start.countDown();

            List<Integer> statuses = attempts.stream().map(CompletableFuture::join)
                    .map(r -> r.getStatusCode().value()).sorted().toList();
            assertThat(statuses).containsExactly(200, 409);
            assertThat(jdbc.queryForObject("select count(*) from claim_status_change where claim_id = ?::uuid "
                    + "and to_status = 'UNDER_REVIEW'", Integer.class, id)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }
}
