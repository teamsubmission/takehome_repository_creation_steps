package com.claimflow.shared.messaging;

import com.claimflow.shared.web.CorrelationId;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.RecordInterceptor;
import org.springframework.util.backoff.ExponentialBackOff;

import java.nio.charset.StandardCharsets;

@Configuration
public class KafkaConfig {

    @Bean
    NewTopic claimEventsTopic(@Value("${claimflow.kafka.partitions:3}") int partitions) {
        return TopicBuilder.name(Topics.CLAIM_EVENTS).partitions(partitions).replicas(1).build();
    }

    /** Same partition count as the source: the recoverer publishes to the same partition number. */
    @Bean
    NewTopic claimEventsDeadLetterTopic(@Value("${claimflow.kafka.partitions:3}") int partitions) {
        return TopicBuilder.name(Topics.CLAIM_EVENTS_DLT).partitions(partitions).replicas(1).build();
    }

    /**
     * Bounded exponential back-off (1s, 2s, 4s), then dead-letter. Poison messages skip retries.
     * Spring Boot wires this into every listener container factory.
     */
    @Bean
    CommonErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(template,
                (record, ex) -> new TopicPartition(record.topic() + ".DLT", record.partition()));
        ExponentialBackOff backOff = new ExponentialBackOff(1_000L, 2.0);
        backOff.setMaxAttempts(3);
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, backOff);
        handler.addNotRetryableExceptions(UnreadableEventException.class);
        return handler;
    }

    /** Carries the producer's correlation id into consumer logs. */
    @Bean
    RecordInterceptor<String, String> correlationIdRecordInterceptor() {
        return new RecordInterceptor<>() {
            @Override
            public ConsumerRecord<String, String> intercept(ConsumerRecord<String, String> record,
                                                            Consumer<String, String> consumer) {
                Header header = record.headers().lastHeader(Topics.HEADER_CORRELATION_ID);
                if (header != null) {
                    CorrelationId.set(new String(header.value(), StandardCharsets.UTF_8));
                }
                return record;
            }

            @Override
            public void afterRecord(ConsumerRecord<String, String> record, Consumer<String, String> consumer) {
                CorrelationId.clear();
            }
        };
    }
}
