package com.claimflow.integration;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.StreamSupport;

/** Boots the whole service against real infrastructure and drives it over HTTP like a client would. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(ContainersConfig.class)
abstract class IntegrationTest {

    private static final Map<String, String> TOKENS = new ConcurrentHashMap<>();

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    RestClient http() {
        return RestClient.builder().baseUrl("http://localhost:" + port)
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .defaultStatusHandler(status -> true, (request, response) -> { })
                .build();
    }

    /** Token for a seeded demo user, by display name. Cached per name (key pair lives as long as the context). */
    String tokenFor(String name) {
        return TOKENS.computeIfAbsent(port + name, k -> {
            JsonNode users = http().get().uri("/api/v1/dev/users").retrieve().body(JsonNode.class);
            String id = StreamSupport.stream(users.spliterator(), false)
                    .filter(u -> u.path("name").asText().equals(name)).findFirst().orElseThrow()
                    .path("id").asText();
            return http().post().uri("/api/v1/dev/token").body(Map.of("userId", id)).retrieve()
                    .body(JsonNode.class).path("accessToken").asText();
        });
    }

    UUID userId(String name) {
        return jdbc.queryForObject("select id from dev_user where name = ?", UUID.class, name);
    }

    ResponseEntity<JsonNode> call(HttpMethod method, String path, String user, Object body) {
        return call(method, path, user, body, Map.of());
    }

    ResponseEntity<JsonNode> call(HttpMethod method, String path, String user, Object body,
                                  Map<String, String> headers) {
        RestClient.RequestBodySpec spec = http().method(method).uri(path);
        if (user != null) {
            spec.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenFor(user));
        }
        headers.forEach(spec::header);
        if (body != null) {
            spec.body(body);
        }
        return spec.retrieve().toEntity(JsonNode.class);
    }

    /** First policy of the given product held by the named claimant. */
    String policyOf(String claimant, String product) {
        JsonNode policies = call(HttpMethod.GET, "/api/v1/policies/mine", claimant, null).getBody();
        return StreamSupport.stream(policies.spliterator(), false)
                .filter(p -> p.path("product").asText().equals(product) && p.path("status").asText().equals("ACTIVE"))
                .findFirst().orElseThrow().path("policyNumber").asText();
    }

    Map<String, Object> newClaim(String policyNumber, String estimatedLoss) {
        return Map.of("policyNumber", policyNumber, "type", "MOTOR",
                "incidentDate", java.time.LocalDate.now(java.time.ZoneId.of("Asia/Singapore")).minusDays(2).toString(),
                "description", "Rear-ended at a traffic light on Orchard Road",
                "location", "Orchard Road", "estimatedLoss", new java.math.BigDecimal(estimatedLoss));
    }

    ResponseEntity<JsonNode> submit(String claimant, Map<String, Object> claim) {
        return call(HttpMethod.POST, "/api/v1/claims", claimant, claim,
                Map.of("Idempotency-Key", UUID.randomUUID().toString()));
    }
}
