# ADR 0002 — What is synchronous REST, what is Kafka

**Status:** Accepted

## Decision

| Interaction | Transport | Reason |
|---|---|---|
| All commands: submit, pick up, request/provide info, change reserve, decide, settle, withdraw | REST | A person is waiting and needs an immediate, consistent outcome: 201, 409 (lost a race) or 422 (rule broken). |
| Claim detail, my claims, staff queue | REST over the write model | Read-your-writes: after acting, the user must see their own change. |
| Workload, team performance, exposure | REST over a **projection fed by Kafka** | Aggregate views tolerate seconds of lag. Computing them asynchronously keeps GROUP BY work off the command path. |
| Projection updates, claimant notifications | Kafka consumers | Side effects must never fail or slow a user's command. They get retries and a DLT. |
| Audit trail (`claim_status_change`, `claim_reserve_movement`) | **Same DB transaction** | An audit trail that can lag or land in a DLT isn't an audit trail. |

Topic `claims.claim-events.v1`, **key = claimId**, so all events for one claim go to one partition in order. Each event also carries a per-claim `sequence`, so consumers can drop stale or replayed events independently of the broker.

## How the async gap is handled across tiers
- Commands return the updated claim, so the UI renders the user's own change from the response.
- Dashboards return `asOf` (the timestamp of the newest event in the read model) and refresh every 15 s. Lag is visible, not surprising.
- Redis caches on the read models are evicted after the projection transaction commits (ADR 0006).

## Rejected
- **Kafka for commands (async request/reply):** pushes correlation, timeouts and "is my claim submitted?" uncertainty onto every client, for no gain at this volume.
- **Synchronous projection updates:** couples reporting failures to claim handling.
