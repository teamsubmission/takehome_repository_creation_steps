# Event catalogue — `claims.claim-events.v1`

**Producer:** claims module, via the transactional outbox.
**Key:** `claimId` (per-claim ordering).
**Partitions:** 3.
**DLT:** `claims.claim-events.v1.DLT`.

## Envelope (schemaVersion 1)

```json
{
  "eventId": "7d0c3c8e-5b7e-4a3a-9a59-0c7b2f6e1a10",
  "eventType": "ClaimApproved",
  "schemaVersion": 1,
  "occurredAt": "2026-12-05T08:15:30.123Z",
  "aggregateId": "3f2b8c1e-6a2d-4c55-9a43-0d2a51f0b7aa",
  "aggregateSequence": 6,
  "correlationId": "0b6f1d7e-3c1a-4f7b-8d55-2a9e6c4b1f00",
  "payload": { "...": "event-specific, see below" }
}
```

Kafka headers duplicate `eventId`, `eventType` and `correlationId`, so the stream can be filtered and traced without parsing the body.

Every payload contains: `claimId`, `claimNumber`, `claimantId`, `sequence` (1, 2, 3 … per claim) and `occurredAt`. Money is `{ "amount": 4200.00, "currency": "SGD" }`.

| eventType | Additional payload | Raised when | Consumers |
|---|---|---|---|
| `ClaimSubmitted` | `policyId`, `type`, `market`, `incidentDate`, `reserve` | First notice of loss accepted | workload (creates projection), notification |
| `ClaimAssigned` | `handlerId` | Handler picks up a claim | workload, notification |
| `InformationRequested` | `requestId`, `question` | Handler asks the claimant | workload, notification |
| `InformationProvided` | `requestId` | Claimant answers | workload |
| `ReserveChanged` | `previous`, `current`, `reason` | Handler revalues the reserve | workload |
| `ClaimApproved` | `amount` | Approved (reserve becomes the amount) | workload, notification |
| `ClaimRejected` | `reasonCode` | Rejected (reserve released) | workload, notification |
| `ClaimSettled` | `amount` | Paid (reserve released) | workload, notification |
| `ClaimWithdrawn` | — | Claimant withdraws (reserve released) | workload, notification |

## Consumer contract
- At-least-once delivery. Deduplicate on `eventId` (`processed_event`) **and** ignore `sequence ≤ last applied`.
- Unknown `eventType` or `schemaVersion` goes to the DLT without retries.
- Each consumer has its own group id (`workload-projection`, `notification`), so they progress independently.

## Evolution rules
- Additive, optional fields only within v1.
- A breaking change gets a new topic (`claims.claim-events.v2`), dual-published during migration.
