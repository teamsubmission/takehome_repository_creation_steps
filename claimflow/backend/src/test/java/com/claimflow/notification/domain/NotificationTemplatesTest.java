package com.claimflow.notification.domain;

import com.claimflow.shared.domain.Money;
import com.claimflow.shared.events.ClaimEvent;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationTemplatesTest {

    static final UUID CLAIM = UUID.randomUUID();
    static final UUID CLAIMANT = UUID.randomUUID();
    static final String REF = "CLM-ID-2026-000009";
    static final Instant AT = Instant.parse("2026-12-01T00:00:00Z");

    @Test
    void claimantFacingEventsProduceMessagesWithReferenceAndFormattedMoney() {
        assertThat(NotificationTemplates.messageFor(new ClaimEvent.ClaimApproved(CLAIM, REF, CLAIMANT, 5, AT,
                Money.of("12500000", "IDR")))).hasValueSatisfying(m -> assertThat(m)
                .contains(REF).contains("IDR 12,500,000.00").contains("approved"));
        assertThat(NotificationTemplates.messageFor(new ClaimEvent.ClaimRejected(CLAIM, REF, CLAIMANT, 5, AT,
                "POLICY_EXCLUSION"))).hasValueSatisfying(m -> assertThat(m).contains("policy exclusion"));
        assertThat(NotificationTemplates.messageFor(new ClaimEvent.InformationRequested(CLAIM, REF, CLAIMANT, 3, AT,
                UUID.randomUUID(), "Send photos"))).hasValueSatisfying(m -> assertThat(m).endsWith("Send photos"));
        assertThat(NotificationTemplates.messageFor(new ClaimEvent.ClaimAssigned(CLAIM, REF, CLAIMANT, 2, AT,
                UUID.randomUUID()))).isPresent();
        assertThat(NotificationTemplates.messageFor(new ClaimEvent.ClaimSettled(CLAIM, REF, CLAIMANT, 7, AT,
                Money.of("10", "SGD")))).hasValueSatisfying(m -> assertThat(m).contains("SGD 10.00"));
        assertThat(NotificationTemplates.messageFor(new ClaimEvent.ClaimWithdrawn(CLAIM, REF, CLAIMANT, 2, AT)))
                .isPresent();
    }

    @Test
    void internalEventsAreNotNotified() {
        assertThat(NotificationTemplates.messageFor(new ClaimEvent.ReserveChanged(CLAIM, REF, CLAIMANT, 3, AT,
                Money.of("1", "SGD"), Money.of("2", "SGD"), "x"))).isEmpty();
        assertThat(NotificationTemplates.messageFor(new ClaimEvent.InformationProvided(CLAIM, REF, CLAIMANT, 4, AT,
                UUID.randomUUID()))).isEmpty();
    }
}
