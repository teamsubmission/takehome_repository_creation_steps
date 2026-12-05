package com.claimflow.integration;

import com.claimflow.shared.messaging.Topics;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class EventPipelineIT extends IntegrationTest {

    @Autowired
    KafkaTemplate<String, String> kafka;
    @Autowired
    KafkaAdmin kafkaAdmin;

    private BigDecimal sgdExposure(String manager) {
        JsonNode exposure = call(HttpMethod.GET, "/api/v1/exposure", manager, null).getBody();
        for (JsonNode currency : exposure.path("currencies")) {
            if (currency.path("currency").asText().equals("SGD")) {
                return currency.path("outstanding").decimalValue();
            }
        }
        return BigDecimal.ZERO;
    }

    @Test
    void newClaimFlowsThroughOutboxAndKafkaIntoExposureDespiteTheCache() {
        await().atMost(Duration.ofSeconds(20)).until(() ->
                jdbc.queryForObject("select count(*) from outbox_event where published_at is null", Integer.class) == 0);
        BigDecimal before = sgdExposure("Grace Teo"); // also primes the Redis cache

        submit("Chloe Lim", newClaim(policyOf("Chloe Lim", "MOTOR"), "3333"));

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                assertThat(sgdExposure("Grace Teo")).isEqualByComparingTo(before.add(new BigDecimal("3333"))));
    }

    @Test
    void redeliveredEventIsAcknowledgedButNotAppliedTwice() {
        String id = submit("Rajesh Kumar", newClaim(policyOf("Rajesh Kumar", "MOTOR"), "700"))
                .getBody().path("id").asText();
        await().atMost(Duration.ofSeconds(20)).until(() -> jdbc.queryForObject(
                "select count(*) from notification where claim_id = ?::uuid", Integer.class, id) == 1);

        Map<String, Object> outbox = jdbc.queryForMap(
                "select event_id, envelope::text as envelope from outbox_event where aggregate_id = ?::uuid", id);
        ProducerRecord<String, String> duplicate = new ProducerRecord<>(Topics.CLAIM_EVENTS, id,
                (String) outbox.get("envelope"));
        duplicate.headers().add(Topics.HEADER_EVENT_ID, outbox.get("event_id").toString().getBytes(StandardCharsets.UTF_8));
        kafka.send(duplicate);

        await().during(Duration.ofSeconds(3)).atMost(Duration.ofSeconds(6)).untilAsserted(() -> {
            assertThat(jdbc.queryForObject("select count(*) from notification where claim_id = ?::uuid",
                    Integer.class, id)).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from processed_event where event_id = ?",
                    Integer.class, outbox.get("event_id"))).isEqualTo(2); // one row per consumer, not per delivery
        });
    }

    @Test
    void poisonMessageGoesStraightToTheDeadLetterTopic() {
        String marker = "not-an-envelope-" + UUID.randomUUID();
        kafka.send(Topics.CLAIM_EVENTS, UUID.randomUUID().toString(), marker);

        Map<String, Object> config = new HashMap<>(kafkaAdmin.getConfigurationProperties());
        config.put(ConsumerConfig.GROUP_ID_CONFIG, "dlt-probe-" + UUID.randomUUID());
        config.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(config, new StringDeserializer(),
                new StringDeserializer())) {
            consumer.subscribe(List.of(Topics.CLAIM_EVENTS_DLT));
            await().atMost(Duration.ofSeconds(30)).until(() -> {
                for (var record : consumer.poll(Duration.ofMillis(500))) {
                    if (marker.equals(record.value())) {
                        return true;
                    }
                }
                return false;
            });
        }
    }
}
