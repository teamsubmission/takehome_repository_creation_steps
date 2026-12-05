package com.claimflow.notification.application;

import com.claimflow.notification.application.port.NotificationRepository;
import com.claimflow.notification.application.port.NotificationSender;
import com.claimflow.notification.domain.Notification;
import com.claimflow.shared.domain.ActionForbiddenException;
import com.claimflow.shared.domain.Actor;
import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.Money;
import com.claimflow.shared.domain.ProductType;
import com.claimflow.shared.domain.Role;
import com.claimflow.shared.events.ClaimEvent;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class NotificationUseCasesTest {

    static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");

    NotificationRepository repository = mock(NotificationRepository.class);
    NotificationSender sender = mock(NotificationSender.class);
    RecordNotificationUseCase record = new RecordNotificationUseCase(repository, sender, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void recordsAndSendsClaimantNotification() {
        UUID eventId = UUID.randomUUID();
        UUID claimant = UUID.randomUUID();
        record.handle(eventId, new ClaimEvent.ClaimSubmitted(UUID.randomUUID(), "CLM-SG-2026-000001", claimant, 1, NOW,
                UUID.randomUUID(), ProductType.MOTOR, Market.SG, LocalDate.parse("2026-11-30"), Money.of("1", "SGD")));

        ArgumentCaptor<Notification> saved = ArgumentCaptor.forClass(Notification.class);
        verify(repository).save(saved.capture());
        verify(sender).send(saved.getValue());
        assertThat(saved.getValue().eventId()).isEqualTo(eventId);
        assertThat(saved.getValue().claimantId()).isEqualTo(claimant);
        assertThat(saved.getValue().channel()).isEqualTo(Notification.Channel.STUB);
        assertThat(saved.getValue().createdAt()).isEqualTo(NOW);
    }

    @Test
    void ignoresInternalEvents() {
        record.handle(UUID.randomUUID(), new ClaimEvent.InformationProvided(UUID.randomUUID(), "CLM-SG-2026-000001",
                UUID.randomUUID(), 4, NOW, UUID.randomUUID()));
        verifyNoInteractions(repository, sender);
    }

    @Test
    void claimantsReadTheirOwnFeed() {
        Actor claimant = new Actor(UUID.randomUUID(), Role.CLAIMANT, Market.SG);
        when(repository.latestFor(claimant.id(), ListMyNotificationsUseCase.LIMIT)).thenReturn(List.of());
        ListMyNotificationsUseCase list = new ListMyNotificationsUseCase(repository);

        assertThat(list.handle(claimant)).isEmpty();
        assertThatThrownBy(() -> list.handle(new Actor(UUID.randomUUID(), Role.HANDLER, Market.SG)))
                .isInstanceOf(ActionForbiddenException.class);
        verify(repository).latestFor(any(), org.mockito.ArgumentMatchers.eq(50));
    }
}
