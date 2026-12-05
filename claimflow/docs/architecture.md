# Architecture

## Scope: what was built and why
Most of the time went on the backend, as the brief asks. It's the system of record and where the hard problems are: lifecycle integrity, money, concurrency, and consistency between the claim and the read models. The Angular app covers every role's core journey, but on a deliberately plain UI.

## C4 — Context

```mermaid
flowchart LR
    claimant([Claimant]) -- report, track, respond --> cf[ClaimFlow]
    handler([Claims handler]) -- pick up, assess, decide, settle --> cf
    manager([Claims manager]) -- workload, exposure --> cf
    cf -. "future: policy admin, payments, email/SMS, IdP" .-> ext[(Enterprise systems)]
```

## C4 — Containers

```mermaid
flowchart LR
    ui["Angular SPA<br/>(nginx, :4200)"] -- "REST /api/v1 (JWT)" --> api
    subgraph api["claims-service (Spring Boot, :8080)"]
      direction TB
      claims[claims module] --> policy[policy module]
      claims -- outbox --> relay[outbox relay]
      workload[workload module]
      notification[notification module]
    end
    api -- JPA / JDBC --> pg[(PostgreSQL 16)]
    relay -- "claims.claim-events.v1<br/>key=claimId" --> kafka{{Kafka KRaft}}
    kafka --> workload
    kafka --> notification
    workload -- "cache: exposure, team" --> redis[(Redis)]
```

## C4 — Components (claims module, hexagonal)

```mermaid
flowchart TB
    subgraph api_layer[api]
      ctl["ClaimantController / HandlingController / ClaimsController<br/>implement generated OpenAPI interfaces"]
      map[ClaimApiMapper — MapStruct]
    end
    subgraph app_layer[application]
      uc["SubmitClaim, PickUpClaim, RequestInformation, ProvideInformation,<br/>ChangeReserve, DecideClaim, SettleClaim, WithdrawClaim, GetClaim, SearchClaims, ListMyClaims"]
      ports{{"ports: ClaimRepository, ClaimQueryRepository, IdempotencyKeyStore"}}
    end
    subgraph domain_layer[domain — pure Java]
      agg["Claim aggregate<br/>state machine, rules, events"]
      vo["Money, Cover, ClaimNumber, Decision, ..."]
    end
    subgraph infra_layer[infrastructure]
      jpa["JpaClaimRepository<br/>(entity sync + OutboxWriter, one tx)"]
      q[JpaClaimQueryRepository — Specifications]
      idem[JdbcIdempotencyKeyStore]
      seed["LocalClaimSeeder (local profile)"]
    end
    ctl --> uc --> agg
    uc --> ports
    jpa -.implements.-> ports
    q -.implements.-> ports
    idem -.implements.-> ports
```

Rules enforced by `ArchitectureTest`: dependencies point inward only; the domain has no framework imports; the application layer never touches JPA, Kafka, JDBC or web types; generated DTOs stay at the edge; `workload` and `notification` don't depend on `claims`; no field injection; the domain never calls `now()`.

## Request flow — handler approves a claim

```mermaid
sequenceDiagram
    autonumber
    participant UI as Angular
    participant C as HandlingController
    participant U as DecideClaimUseCase
    participant A as Claim (aggregate)
    participant R as JpaClaimRepository
    participant DB as PostgreSQL
    UI->>C: POST /claims/{id}/decision {APPROVED, 4200}
    C->>U: handle(actor from JWT, id, command)
    U->>R: findById (visible to actor? else 404)
    U->>A: approve(actor, 4200, now)
    Note over A: role → assigned? (403) → UNDER_REVIEW→APPROVED? (409)<br/>→ ≤ sum insured − excess? (422)
    A-->>U: status change + reserve movement + ClaimApproved event
    U->>R: save(claim)
    R->>DB: UPDATE claim … WHERE version = n (optimistic lock)<br/>INSERT status_change, reserve_movement, outbox_event
    DB-->>R: commit (all or nothing)
    C-->>UI: 200 ClaimDetail (allowedActions now [SETTLE])
```

## Event flow — outbox to read models

```mermaid
sequenceDiagram
    autonumber
    participant DB as outbox_event
    participant Relay as OutboxRelay (250 ms)
    participant K as Kafka claims.claim-events.v1
    participant W as WorkloadProjectionListener
    participant N as NotificationListener
    participant Redis
    Relay->>DB: SELECT … WHERE published_at IS NULL FOR UPDATE SKIP LOCKED
    Relay->>K: send(key=claimId, envelope) acks=all, idempotent
    Relay->>DB: SET published_at
    K->>W: ClaimApproved
    W->>W: tx: processed_event insert (dup → skip), apply if sequence > last
    W-->>Redis: afterCommit: evict exposure + team caches
    K->>N: ClaimApproved
    N->>N: tx: processed_event insert, notification row, stub send (log ids only)
    Note over K,N: failure → 1s/2s/4s retries → claims.claim-events.v1.DLT
```

## Frontend
- **One Angular app, three role areas** (`/claimant`, `/staff`, `/manager`). Each is lazy-loaded behind a `canMatch` role guard, so a claimant never downloads staff code. The guards are UX only; the API enforces everything.
- **Generated client** from the same `openapi.yaml`, plus interceptors for the bearer token, `X-Correlation-Id`, and problem-details-to-toast. Problem details show the correlation id so support can find the log line.
- **Server-driven actions:** the claim detail screen renders action panels from `allowedActions`, so lifecycle rules aren't re-implemented in TypeScript.
- **Async handling:** actions render from the command response. Dashboards show `asOf` and refresh every 15 s.

## Cross-cutting
- **Errors:** RFC 9457 everywhere, including 401/403 from the security filter chain, with a stable `code` and `correlationId`.
- **Logging:** structured JSON (ECS). The correlation id is in the MDC, copied onto Kafka headers and restored in consumers. No personal data is logged: identifiers only, and notification bodies aren't logged.
- **Health:**
  - `/actuator/health/liveness` checks the process.
  - `/actuator/health/readiness` checks DB, Redis and Kafka (custom indicator). Compose gates startup on it.
- **Metrics:** `/actuator/prometheus`, including `claimflow.outbox.pending`.
- **Configuration:** 12-factor, every environment value from env vars. Profiles: `local` (seed + dev tokens) and `test`.
