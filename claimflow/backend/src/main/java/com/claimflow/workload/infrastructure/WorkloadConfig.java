package com.claimflow.workload.infrastructure;

import com.claimflow.workload.application.ExposureView;
import com.claimflow.workload.application.TeamWorkloadView;
import com.claimflow.workload.application.WorkloadCaches;
import com.claimflow.workload.domain.Sla;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.cache.RedisCacheManagerBuilderCustomizer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;

import java.time.Duration;

@Configuration
@EnableCaching
class WorkloadConfig {

    @Bean
    Sla decisionSla(@Value("${claimflow.workload.sla-days:14}") int days) {
        return new Sla(days);
    }

    /**
     * Typed JSON per cache (no polymorphic type info in Redis, so a class rename cannot turn into a
     * deserialisation gadget). Short TTL is the safety net if an eviction is ever missed.
     */
    @Bean
    RedisCacheManagerBuilderCustomizer workloadCaches(ObjectMapper mapper,
                                                      @Value("${claimflow.cache.ttl:30s}") Duration ttl) {
        return builder -> builder
                .withCacheConfiguration(WorkloadCaches.EXPOSURE, typed(mapper, ExposureView.class, ttl))
                .withCacheConfiguration(WorkloadCaches.TEAM_WORKLOAD, typed(mapper, TeamWorkloadView.class, ttl));
    }

    private static <T> RedisCacheConfiguration typed(ObjectMapper mapper, Class<T> type, Duration ttl) {
        return RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(ttl)
                .disableCachingNullValues()
                .prefixCacheNameWith("claimflow:")
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(
                        new Jackson2JsonRedisSerializer<>(mapper, type)));
    }
}
