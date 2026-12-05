# ADR 0003 — Transactional outbox

**Status:** Accepted

## Problem
"Save the claim, then publish to Kafka" is a dual write. A crash between the two loses the event, so exposure is silently wrong forever. Publishing first and saving second can emit an event for a change that never committed.

## Decision
- `JpaClaimRepository.save` writes the aggregate, its audit rows and an `outbox_event` row **in one transaction**. `OutboxWriter` uses `Propagation.MANDATORY`, so it cannot run outside one.
- `OutboxRelay` polls unpublished rows in id order, `FOR UPDATE SKIP LOCKED`, and sends them with an idempotent producer (`acks=all`). It marks rows published and stops the batch at the first failure, so per-claim order is never broken.
- Delivery is **at-least-once**. Consumers are idempotent: `processed_event(event_id, consumer)` is written in the same transaction as the side effect, and duplicates are acknowledged and skipped. The projection additionally ignores events whose `sequence` is at or below what it has already applied.
- Failures retry with bounded exponential back-off (1 s, 2 s, 4 s), then go to `claims.claim-events.v1.DLT`. Unreadable messages go straight to the DLT.
- `claimflow.outbox.pending` (gauge) shows relay lag.

## Consequences
- Event latency is the poll interval (250 ms by default).
- The outbox table grows. A retention job for published rows is listed in next-steps.
- CDC (Debezium) would remove polling. It wasn't chosen because it adds a Kafka Connect cluster to a five-minute local setup.
