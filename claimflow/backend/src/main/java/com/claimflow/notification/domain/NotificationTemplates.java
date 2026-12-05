package com.claimflow.notification.domain;

import com.claimflow.shared.domain.Money;
import com.claimflow.shared.events.ClaimEvent;

import java.util.Optional;

/**
 * What the claimant is told for each event. Internal events (reserve changes, the claimant's own
 * response) produce no notification. Messages carry the claim number, never personal data.
 */
public final class NotificationTemplates {

    private NotificationTemplates() {
    }

    public static Optional<String> messageFor(ClaimEvent event) {
        String ref = event.claimNumber();
        if (event instanceof ClaimEvent.ClaimSubmitted) {
            return Optional.of("We have received your claim " + ref + ". A claims handler will pick it up shortly.");
        }
        if (event instanceof ClaimEvent.ClaimAssigned) {
            return Optional.of("Your claim " + ref + " is now being reviewed by a claims handler.");
        }
        if (event instanceof ClaimEvent.InformationRequested e) {
            return Optional.of("We need more information for claim " + ref + ": " + e.question());
        }
        if (event instanceof ClaimEvent.ClaimApproved e) {
            return Optional.of("Good news: your claim " + ref + " has been approved for " + format(e.amount()) + ".");
        }
        if (event instanceof ClaimEvent.ClaimRejected e) {
            return Optional.of("Your claim " + ref + " has been declined (reason: " + humanise(e.reasonCode())
                    + "). Contact us if you would like to discuss this decision.");
        }
        if (event instanceof ClaimEvent.ClaimSettled e) {
            return Optional.of("Payment of " + format(e.amount()) + " for claim " + ref + " has been released.");
        }
        if (event instanceof ClaimEvent.ClaimWithdrawn) {
            return Optional.of("Your claim " + ref + " has been withdrawn.");
        }
        return Optional.empty();
    }

    static String format(Money money) {
        return String.format("%s %,." + money.currency().getDefaultFractionDigits() + "f",
                money.currency().getCurrencyCode(), money.amount());
    }

    private static String humanise(String code) {
        return code.toLowerCase().replace('_', ' ');
    }
}
