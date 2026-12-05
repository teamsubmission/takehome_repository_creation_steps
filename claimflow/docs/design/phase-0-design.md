# Phase 0 — Design (for approval, no code yet)

Status: **APPROVED 2026-12-05** — all four ⚑ changes accepted (owner delegated the call to the AI). Phases 1–7 run without per-phase gates.

> **As-built deviations (Phase 7):**
> - **Decision:** stored as columns on `claim` (`decision_outcome`, `decision_amount`, …), not in a separate `DECISION` table. It is 0..1 per claim and is always loaded with the claim.
> - **`DocumentRef`:** cut. It added no behaviour without real binary storage; see `docs/next-steps.md`.
>
> The model below is kept as approved; `docs/architecture.md` and the Flyway migrations are authoritative.

---

## 1. Domain model

### 1.1 Entities and ownership

| Module | Entity | Notes |
|---|---|---|
| policy | `Policy` | Read-only seeded reference data. `holderId` → `Claimant`. |
| policy | `Claimant` | Seeded people (id, name, email, phone, market). Personal data — masked in logs. |
| claims | `Claim` (aggregate root) | Owns `StatusChange`, `InformationRequest`, `Decision`, `ReserveMovement`, `DocumentRef`. All changes go through the root. `@Version` for optimistic locking. |
| claims | `StatusChange` | Audit trail: from, to, actor, reason, at. Written **in the same transaction** as the change. |
| claims | `InformationRequest` | question, requestedBy/At, response, respondedAt, status (OPEN / ANSWERED). At most one OPEN at a time. |
| claims | `Decision` | outcome (APPROVED/REJECTED), amount (Money, approve only), reasonCode, notes, decidedBy/At. 0..1 per claim. |
| claims | `ReserveMovement` **⚑ CHANGE (addition)** | previous → new reserve, actor, reason, at. Reserve history is what auditors and actuaries ask for first, and it's what drives `ReserveChanged`. |
| claims | `DocumentRef` | Metadata only (name, contentType, uploadedAt). Binary storage is out of scope. |
| workload | `Team`, `StaffMember` | Seeded. StaffMember has role HANDLER/MANAGER, market, team. |
| workload | `ClaimProjection` | Denormalised read model built from events: status, market, type, handler, reserve, currency, submittedAt, decidedAt. Exposure and workload queries are `GROUP BY`s over this one table. |
| notification | `Notification` | claimId, claimantId, eventType, channel=STUB, message, createdAt. |

`Money` = `record Money(BigDecimal amount, Currency currency)`. Scale per ISO currency (IDR 0 dp, others 2 dp), `RoundingMode.HALF_EVEN`. Adding or comparing values in different currencies throws.

### 1.2 ER diagram

```mermaid
erDiagram
    CLAIMANT ||--o{ POLICY : holds
    POLICY ||--o{ CLAIM : "covers"
    CLAIMANT ||--o{ CLAIM : reports
    STAFF_MEMBER }o--|| TEAM : "belongs to"
    STAFF_MEMBER |o--o{ CLAIM : "assigned to"
    CLAIM ||--o{ STATUS_CHANGE : "audit trail"
    CLAIM ||--o{ INFORMATION_REQUEST : has
    CLAIM ||--o| DECISION : "decided by"
    CLAIM ||--o{ RESERVE_MOVEMENT : "reserve history"
    CLAIM ||--o{ DOCUMENT_REF : "metadata only"
    CLAIM ||--|| CLAIM_PROJECTION : "projected (async)"
    CLAIM ||--o{ NOTIFICATION : "notified (async)"

    POLICY {
        uuid id PK
        string policy_number UK
        uuid holder_id FK
        string product "MOTOR|PROPERTY"
        string market "SG|HK|AU|MY|TH|ID"
        string currency
        decimal sum_insured
        decimal excess
        date effective_from
        date expires_on
        string status "ACTIVE|LAPSED|CANCELLED"
    }
    CLAIM {
        uuid id PK
        string claim_number UK "CLM-SG-2026-000123"
        uuid policy_id FK
        uuid claimant_id FK
        string type
        string market
        date incident_date
        timestamptz reported_at
        text description
        string location
        string status
        uuid assigned_handler_id FK "nullable"
        decimal estimated_loss
        decimal reserve_amount
        decimal approved_amount "nullable"
        string currency
        bigint version
        timestamptz created_at
        timestamptz updated_at
    }
    STATUS_CHANGE {
        bigint id PK
        uuid claim_id FK
        string from_status "nullable on create"
        string to_status
        string actor_id
        string reason
        timestamptz occurred_at
    }
    INFORMATION_REQUEST {
        uuid id PK
        uuid claim_id FK
        text question
        string requested_by
        timestamptz requested_at
        text response
        timestamptz responded_at
        string status "OPEN|ANSWERED"
    }
    DECISION {
        uuid claim_id PK_FK
        string outcome
        decimal amount
        string reason_code
        text notes
        string decided_by
        timestamptz decided_at
    }
    RESERVE_MOVEMENT {
        bigint id PK
        uuid claim_id FK
        decimal previous_amount
        decimal new_amount
        string actor_id
        string reason
        timestamptz occurred_at
    }
    CLAIM_PROJECTION {
        uuid claim_id PK
        string status
        string market
        string type
        uuid handler_id
        decimal reserve_amount
        string currency
        timestamptz submitted_at
        timestamptz decided_at
        bigint last_event_version
    }
```

Infrastructure tables (not domain): `idempotency_key(key, claimant_id, request_hash, claim_id, created_at)`, `outbox_event(id, aggregate_id, event_type, payload jsonb, headers jsonb, created_at, published_at)`, `processed_event(event_id, consumer, processed_at)` with a unique constraint on `(event_id, consumer)`, and `claim_number_seq` per market/year.

---

## 2. Claim lifecycle

```mermaid
stateDiagram-v2
    [*] --> SUBMITTED : submit (claimant)
    SUBMITTED --> UNDER_REVIEW : pickUp (handler)
    SUBMITTED --> WITHDRAWN : withdraw (owning claimant)
    UNDER_REVIEW --> AWAITING_INFORMATION : requestInfo (assigned handler)
    AWAITING_INFORMATION --> UNDER_REVIEW : provideInfo (owning claimant)
    UNDER_REVIEW --> APPROVED : approve (assigned handler)
    UNDER_REVIEW --> REJECTED : reject + reasonCode (assigned handler)
    APPROVED --> SETTLED : settle (assigned handler)
    WITHDRAWN --> [*]
    REJECTED --> [*]
    SETTLED --> [*]
```

The transition table lives in `ClaimStatus` (an enum with the allowed transitions), and the `Claim` aggregate methods enforce it. An illegal transition throws `IllegalClaimTransition`, which maps to **409** with `code=CLAIM_ILLEGAL_TRANSITION`.

Business rules enforced in the domain:

| Rule | Where | HTTP |
|---|---|---|
| Policy active on incident date, product matches claim type, incident not in future | `FirstNoticeOfLoss` policy check (domain service, policy data via port) | 422 `POLICY_NOT_ACTIVE` / `PRODUCT_MISMATCH` |
| Approved amount ≤ sumInsured − excess, same currency | `Claim.approve` | 422 `AMOUNT_EXCEEDS_COVER` |
| Rejection requires reasonCode | `Claim.reject` | 422 `REASON_REQUIRED` |
| Only the assigned handler acts on a claim | `Claim.*` (actor check) | 403 `NOT_ASSIGNED_HANDLER` |
| Claimant only sees and acts on their own claims | application layer (query scoping) | 404 (not 403, so other people's claim IDs aren't revealed) |
| Manager sees everything in their market | application layer | 404 outside market |
| Concurrent pick-up | `@Version` | 409 `CONCURRENT_MODIFICATION` |

### 2.1 Reserve rule — **⚑ CHANGE (needs your decision)**
The prompt defines exposure as a sum of reserves but never says who sets the first one. If SUBMITTED claims had no reserve, exposure would be understated exactly where managers most need it. Proposal:

- FNOL captures the claimant's `estimatedLoss`.
- On submit, the system sets an **initial formula reserve = min(estimatedLoss, sumInsured − excess)**. This is common practice for an initial case reserve.
- The handler adjusts it with `PUT /reserve`, which records a `ReserveMovement` and emits `ReserveChanged`.
- On approve, reserve = approved amount. On settle, reject or withdraw, reserve = 0.

### 2.2 Exposure
Outstanding exposure = Σ reserve over claims in SUBMITTED, UNDER_REVIEW, AWAITING_INFORMATION and APPROVED. It is reported **per currency**, broken down by market × type. There is **no base-currency total** in the Must scope, which avoids a fake FX table. If you want one, it gets a static, clearly labelled FX table (Should).

---

## 3. Module map

```mermaid
flowchart LR
    subgraph claims-service [claims-service — one Spring Boot deployable]
      direction LR
      C[claims<br/>Claim aggregate, use cases]
      P[policy<br/>read-only reference]
      W[workload<br/>projection + exposure]
      N[notification<br/>stub delivery]
      C -- "PolicyLookup port (in-process call)" --> P
      C -- "outbox row (same tx)" --> OB[(outbox_event)]
    end
    OB -- relay --> K{{Kafka<br/>claims.claim-events.v1<br/>key = claimId}}
    K --> W
    K --> N
    K -. after retries .-> DLT{{claims.claim-events.v1.DLT}}
    W --> R[(Redis cache:<br/>exposure, team workload)]
```

Module rules, enforced by ArchUnit:
- A module only references another module's `application` API, never its `domain` or `infrastructure`. The one cross-module call is claims → policy through the `PolicyLookup` port.
- `workload` and `notification` don't depend on `claims` at all. They only see the event contract (`events` shared package: envelope + payload records). That's what makes them extractable.
- Within a module: `api → application → domain`, `infrastructure → application/domain`. `domain` has zero `org.springframework`, `jakarta.persistence` or `org.apache.kafka` imports.

---

## 4. REST vs Kafka

| Interaction | Transport | Why |
|---|---|---|
| Submit, pick up, request info, respond, reserve, decide, settle, withdraw | REST, sync | The user is waiting and needs an immediate, consistent answer (201/409/422). The state change commits atomically with its audit row and outbox row. |
| Claim detail, my claims, handler queue | REST, sync, read from the **claims** tables | Must reflect the user's own action immediately (read-your-writes). |
| Workload counts, team performance, exposure | REST read from the **projection**, which is fed by Kafka | Aggregate views tolerate seconds of lag. Building them asynchronously keeps aggregate queries off the write path. |
| Projection update, claimant notification | Kafka consumers | Side effects. They must not fail or slow down the user's command, and they need retry and DLT. |
| Audit trail | **Synchronous, same transaction** — **⚑ CHANGE** | The prompt lists "audit" as a Kafka consumer. I recommend against it: an audit trail that can lag or land in a DLT isn't an audit trail. `status_change` is written in the claim transaction. The Kafka stream is still there for downstream audit or data-warehouse consumers. |

---

## 5. Event catalogue

Envelope (JSON, schemaVersion 1):

```json
{
  "eventId": "uuid",
  "eventType": "ClaimApproved",
  "schemaVersion": 1,
  "occurredAt": "2026-12-05T08:15:30Z",
  "aggregateId": "claim uuid",
  "aggregateVersion": 4,
  "correlationId": "uuid from X-Correlation-Id",
  "payload": { }
}
```

`aggregateVersion` was added so the projection can ignore out-of-order or stale events (`last_event_version`), on top of the `processed_event` dedupe.

| Event | Payload (beyond envelope) | Consumers |
|---|---|---|
| `ClaimSubmitted` | claimNumber, policyId, claimantId, type, market, incidentDate, reserve{amount,currency} | workload, notification |
| `ClaimAssigned` | handlerId | workload, notification |
| `InformationRequested` | requestId, question | notification, workload (status) |
| `InformationProvided` | requestId | workload (status) |
| `ReserveChanged` | previous, new (Money), reason | workload |
| `ClaimApproved` | amount (Money) | workload, notification |
| `ClaimRejected` | reasonCode | workload, notification |
| `ClaimSettled` | amount (Money) | workload, notification |
| `ClaimWithdrawn` **⚑ CHANGE (addition)** | — | workload, notification |

`ClaimWithdrawn` is missing from the prompt's list. Without it, a withdrawn claim would stay in exposure forever.

---

## 6. ADRs (one-line decisions)

| ADR | Decision |
|---|---|
| 0001 Modular monolith | One deployable with four modules that have hard boundaries. Small team, domain still being discovered, one transactional boundary for claim consistency. Modules can be extracted later along the event seams. |
| 0002 REST vs Kafka | Commands and reads that need read-your-writes are sync REST. Projections and side effects go over Kafka, keyed by claimId for per-claim ordering. |
| 0003 Transactional outbox | State change, audit row and event row share one DB transaction. A polling relay publishes to Kafka. No dual writes; delivery is at-least-once, made safe by idempotent consumers. |
| 0004 PostgreSQL | Relational integrity for money and lifecycle, `jsonb` for the outbox payload, Flyway-owned schema. |
| 0005 Contract-first | `openapi.yaml` is the source of truth and generates both the Spring interfaces and the Angular client, so the frontend and backend can't drift silently. |
| 0006 Caching | Only exposure and team workload are cached in Redis. Short TTL plus eviction when the projection consumer commits. Claim detail isn't cached because it needs read-your-writes and is a cheap PK lookup. |
| 0007 Auth | OAuth2 resource server with JWT roles. The local profile signs dev tokens with a local key. In production, only the issuer config changes (Keycloak or Entra ID). |

---

## 7. Assumptions (will be copied to `docs/assumptions.md`)

1. Markets SG, HK, AU, MY, TH, ID use currencies SGD, HKD, AUD, MYR, THB, IDR. A claim is in its policy's currency.
2. The claimant must be the policyholder (no third-party claimants in this scope).
3. A handler and a manager each belong to exactly one market and one team.
4. "Pick up" is self-assignment only. Manager reassignment is out of scope (next steps).
5. SLA = a decision within **14 calendar days** of submission. Time spent in AWAITING_INFORMATION is **not** excluded (simplification, documented).
6. Settlement amount = approved amount. No partial or multiple payments.
7. Claim number: `CLM-{market}-{year}-{6-digit per-market sequence}`.

---

## 8. Risks

| Risk | Mitigation |
|---|---|
| **Docker isn't installed on this machine.** Postgres, Kafka, Redis, Testcontainers and `docker compose up` all need it. | Install Docker Desktop or OrbStack before Phase 1. Without it, nothing past the domain unit tests can be verified here. |
| Scope vs the 2–3 h target (8 phases + Angular) | Must list first. Should and Could items only if earlier phases are green. Anything cut goes into `next-steps.md`. |
| openapi-generator + Boot 3 quirks (nullable, jakarta, `JsonNullable`) | Pin the generator version and set `openApiNullable=false` and `useJakartaEe=true`. |
| Kafka startup in compose is slow or memory-hungry | Single KRaft broker with tuned heap and a healthcheck. The app's readiness waits on it. |
| Eventual consistency confuses demo viewers ("I approved it but exposure didn't change") | Expected lag of 1–2 s. Dashboards show an "as of" timestamp. Explain it in the walkthrough as a deliberate choice. |
| Java 17 target compiled on a local JDK 21 | `maven.compiler.release=17` makes javac reject 21-only APIs. The Docker build uses temurin-17. |

---

## 9. Proposed commit message

```
docs: add phase 0 design — domain model, lifecycle, module map, event catalogue
```
