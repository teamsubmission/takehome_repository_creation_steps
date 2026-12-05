package com.claimflow.notification.api;

import com.claimflow.contract.api.NotificationsApi;
import com.claimflow.contract.model.Notification;
import com.claimflow.notification.application.ListMyNotificationsUseCase;
import com.claimflow.shared.security.CurrentActor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.time.ZoneOffset;
import java.util.List;

@RestController
public class NotificationController implements NotificationsApi {

    private final ListMyNotificationsUseCase listMine;
    private final CurrentActor currentActor;

    public NotificationController(ListMyNotificationsUseCase listMine, CurrentActor currentActor) {
        this.listMine = listMine;
        this.currentActor = currentActor;
    }

    @Override
    public ResponseEntity<List<Notification>> listMyNotifications() {
        return ResponseEntity.ok(listMine.handle(currentActor.get()).stream().map(n -> {
            Notification dto = new Notification(n.id(), n.claimId(), n.eventType(), n.message(),
                    n.createdAt().atOffset(ZoneOffset.UTC));
            dto.setClaimNumber(n.claimNumber());
            return dto;
        }).toList());
    }
}
