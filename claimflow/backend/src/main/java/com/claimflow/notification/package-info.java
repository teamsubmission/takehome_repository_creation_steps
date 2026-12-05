/**
 * The <b>notification</b> module: turns claim events (received over Kafka) into messages for the
 * claimant's "Updates" feed. Sending email/SMS is a logging stub ({@code LoggingNotificationSender}) that
 * logs ids only, never personal data.
 */
package com.claimflow.notification;
