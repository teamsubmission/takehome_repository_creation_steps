package com.claimflow.shared.messaging;

import com.claimflow.shared.events.ClaimEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Serialises claim events into the versioned envelope documented in docs/events.md:
 * {@code eventId, eventType, schemaVersion, occurredAt, aggregateId, aggregateSequence, correlationId, payload}.
 */
@Component
public class ClaimEventCodec {

    private static final Map<String, Class<?>> TYPES = Arrays.stream(ClaimEvent.class.getPermittedSubclasses())
            .collect(Collectors.toUnmodifiableMap(Class::getSimpleName, Function.identity()));

    private final ObjectMapper mapper;

    public ClaimEventCodec(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public String encode(ClaimEvent event, UUID eventId, String correlationId) {
        ObjectNode envelope = mapper.createObjectNode();
        envelope.put("eventId", eventId.toString());
        envelope.put("eventType", event.eventType());
        envelope.put("schemaVersion", ClaimEvent.SCHEMA_VERSION);
        envelope.put("occurredAt", event.occurredAt().toString());
        envelope.put("aggregateId", event.claimId().toString());
        envelope.put("aggregateSequence", event.sequence());
        if (correlationId != null) {
            envelope.put("correlationId", correlationId);
        }
        envelope.set("payload", mapper.valueToTree(event));
        try {
            return mapper.writeValueAsString(envelope);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialise " + event.eventType(), e);
        }
    }

    public DecodedEvent decode(String json) {
        try {
            JsonNode envelope = mapper.readTree(json);
            String type = envelope.path("eventType").asText();
            int version = envelope.path("schemaVersion").asInt();
            Class<?> target = TYPES.get(type);
            if (target == null || version != ClaimEvent.SCHEMA_VERSION) {
                throw new UnreadableEventException("Unsupported event " + type + " v" + version, null);
            }
            ClaimEvent event = (ClaimEvent) mapper.treeToValue(envelope.get("payload"), target);
            JsonNode correlation = envelope.get("correlationId");
            return new DecodedEvent(UUID.fromString(envelope.path("eventId").asText()),
                    correlation == null ? null : correlation.asText(), event);
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new UnreadableEventException("Malformed event envelope", e);
        }
    }
}
