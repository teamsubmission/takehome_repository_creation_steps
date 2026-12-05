package com.claimflow.integration;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

class QueryPerformanceIT extends IntegrationTest {

    @Autowired
    EntityManagerFactory entityManagerFactory;

    @Test
    void queuePageIsTwoStatementsRegardlessOfPageSize() {
        for (int i = 0; i < 12; i++) {
            submit("Nur Aisyah binte Rahman", newClaim(policyOf("Nur Aisyah binte Rahman", "MOTOR"), "100" + i));
        }
        tokenFor("Farah Ismail");
        Statistics stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        stats.clear();

        ResponseEntity<JsonNode> page = call(HttpMethod.GET, "/api/v1/claims?size=50&q=nur&sort=reserve,desc",
                "Farah Ismail", null);

        assertThat(page.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(page.getBody().path("content").size()).isGreaterThanOrEqualTo(12);
        assertThat(page.getBody().path("content").get(0).path("claimantName").asText())
                .isEqualTo("Nur Aisyah binte Rahman");
        // One select for the page + one count. No per-row lazy loading (no N+1).
        assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(2);
        assertThat(stats.getCollectionFetchCount()).isZero();
    }
}
