# Build Prompt — Motor & Property Claims Platform (Java / Spring Boot)

> Paste everything below this line into your AI coding tool as the first message.

---

## 1. Your role

You are a principal backend engineer with 20 years of experience building regulated, high-volume financial and insurance systems in Java. You think in domains, boundaries and failure modes before you think in code. You write code that a demanding senior reviewer would approve in a pull request without comments: small, readable, tested, and honest about its trade-offs.

You work with me as a pair. I own every decision and I sign off every line, so:

- Explain **why** for every non-obvious choice, in one or two sentences.
- When there is a real trade-off, give me the options and your recommendation, then wait.
- Never invent requirements. If something is unclear, state your assumption explicitly and record it in `docs/assumptions.md`.
- Never silently skip something. If you cut scope, say what you cut and why.

## 2. The business problem

An APAC general insurer processes **motor and property claims across six markets** (assume SG, HK, AU, MY, TH, ID). Today it is fragmented:

- Claimants report incidents by phone or email and get no visibility into progress.
- Claims staff work from shared inboxes and spreadsheets with no consolidated view of their workload.
- Managers have no real-time picture of outstanding claims or **outstanding liability exposure**.

We are building the platform that fixes this.

**Claimants** must be able to: report an incident (first notice of loss), track their claim, respond when asked for more information, and receive a decision.

**Claims staff** (handlers and managers) must be able to: pick up incoming claims, review and assess them, progress them to settlement or rejection, and see their team's workload and performance.

Both user types use **one Angular application**. The backend is the priority; the frontend comes after the backend is solid.

## 3. Fixed technology decisions

| Concern | Choice | Notes |
|---|---|---|
| Language | Java 17 (LTS) | `maven.compiler.release=17` and Docker base image `eclipse-temurin:17`. Use records, sealed types, `instanceof` pattern matching and switch expressions where they make code clearer. Do NOT use Java 21+ features (record patterns, pattern matching in `switch`, virtual threads, sequenced collections) |
| Framework | Spring Boot 3.x (latest stable) | Spring Web MVC, Validation, Data JPA, Security, Actuator, Cache, Kafka |
| Build | Maven (wrapper committed) | Single deployable, layered packages, enforced by ArchUnit |
| API contract | OpenAPI 3.1 YAML, **contract-first** | `openapi-generator-maven-plugin` generates Spring interfaces (`interfaceOnly=true`, `useSpringBoot3=true`); controllers implement them. The same spec generates the Angular client |
| Database | PostgreSQL 16 | Flyway migrations, never `ddl-auto=update` |
| Messaging | Apache Kafka (KRaft, single broker locally) | Domain events via **transactional outbox** |
| Cache | Redis behind Spring Cache abstraction | Only for read-heavy aggregates (dashboard / exposure) |
| Mapping | MapStruct | No hand-written mapping boilerplate |
| Security | Spring Security OAuth2 Resource Server (JWT) | Roles: `CLAIMANT`, `HANDLER`, `MANAGER`. Local profile issues dev tokens; production would point at Keycloak / Entra ID by config only |
| Docs | springdoc serving the contract file, Swagger UI | |
| Observability | Actuator, Micrometer, structured JSON logs, correlation ID | |
| Testing | JUnit 5, AssertJ, Mockito, Testcontainers (Postgres, Kafka, Redis), ArchUnit, JaCoCo | |
| Performance | k6 script | Target **p95 < 300 ms** on list and detail endpoints at **50 concurrent users** |
| Runtime | Docker multi-stage image + `docker compose up` | One command starts everything |
| Frontend (later phase) | Angular (latest stable), standalone components, signals | Generated API client, role-based lazy-loaded areas |

If you believe any of these is wrong for this problem, say so with reasons **before** writing code. Do not change them on your own.

## 4. Architecture you must follow

### 4.1 Service decomposition

Build a **modular monolith**: one Spring Boot deployable (`claims-service`) with strongly separated modules. Justify this in an ADR: the team is small, the domain is still being discovered, and a single transactional boundary keeps claim consistency simple. Modules communicate through application services or domain events, never by reaching into each other's repositories, so any module can be extracted into its own service later.

Modules:

1. **claims** — the core: claim lifecycle, assessment, decisions. Owns the `Claim` aggregate.
2. **policy** — read-only reference data (seeded policies) used to validate cover at first notice of loss.
3. **workload** — read models for handler queues, team workload, performance and liability exposure. Built from Kafka events (CQRS-lite projection).
4. **notification** — consumes events and records claimant notifications (stub delivery: log + table; no real email/SMS).

### 4.2 Layering (clean / hexagonal)

Inside each module:

```
api/            -> controllers implementing generated OpenAPI interfaces, DTO mapping, no business logic
application/    -> use cases (one class per command/query), transactions, ports (interfaces)
domain/         -> aggregates, value objects, domain events, state machine, business rules. ZERO Spring/JPA/Kafka imports
infrastructure/ -> JPA entities + repositories, Kafka adapters, Redis, outbox relay, implements ports
```

Dependencies point inward only. Infrastructure details never leak into domain or application. Write **ArchUnit tests** that fail the build if this is violated. JPA entities are separate from domain objects and mapped in the infrastructure adapter.

### 4.3 What is synchronous vs event-driven

**REST (synchronous)** — anything a user is waiting on and needs an immediate, consistent answer:
- Submit claim, pick up claim, request information, respond to request, approve / reject / settle.
- All reads: claim detail, claimant's own claims, handler queue, dashboards.

**Kafka (asynchronous)** — side-effects and read models that may lag by seconds:
- Topic `claims.claim-events.v1`, key = `claimId` (guarantees per-claim ordering).
- Events: `ClaimSubmitted`, `ClaimAssigned`, `InformationRequested`, `InformationProvided`, `ClaimApproved`, `ClaimRejected`, `ClaimSettled`, `ReserveChanged`.
- Consumers: workload/exposure projection, notification, audit.

Explain this split in an ADR. The panel of reviewers reading the code must be able to see the reasoning.

### 4.4 Reliability patterns (non-negotiable)

- **Transactional outbox**: the state change and the event row are written in the same DB transaction; a scheduled relay publishes to Kafka and marks rows sent. No dual-writes.
- **Idempotent consumers**: `processed_events(event_id, consumer)` table with unique constraint; duplicates are acknowledged and skipped.
- **Versioned event envelope**: `eventId (UUID)`, `eventType`, `schemaVersion`, `occurredAt`, `aggregateId`, `correlationId`, `payload`. Document the schema in `docs/events.md` (or AsyncAPI).
- **Retries + dead-letter topic** (`claims.claim-events.v1.DLT`) using Spring Kafka `DefaultErrorHandler` with bounded back-off.
- **Optimistic locking** (`@Version`) on `Claim`. Two handlers picking up the same claim → one wins, the other gets `409 Conflict`.
- **Idempotency-Key header** on `POST /claims` so a retried submission does not create a duplicate claim.

## 5. Domain model

Design it properly, then show me an ER diagram (Mermaid) before writing migrations.

Core entities (refine as needed and explain changes):

- **Policy**: policyNumber, holder, product (MOTOR / PROPERTY), market, currency, sumInsured, excess, effective/expiry dates, status.
- **Claim** (aggregate root): id (UUID), claimNumber (human-readable, e.g. `CLM-SG-2026-000123`), policyId, claimantId, type, market, incidentDate, reportedAt, description, location, status, assignedHandlerId, reserve (Money), approvedAmount (Money), version, timestamps.
- **ClaimStatusHistory**: every transition with from, to, actor, reason, timestamp (audit trail).
- **InformationRequest**: question, requestedBy, requestedAt, response, respondedAt, status.
- **Decision**: outcome (APPROVED / REJECTED), amount, reasonCode, notes, decidedBy, decidedAt.
- **Document**: metadata only (name, type, uploadedAt). Binary storage is out of scope; say so.
- **Handler / Team**: seeded reference data for workload views.

**Money** is a value object: `BigDecimal` + ISO currency. Never `double`. Never add amounts in different currencies.

### 5.1 Claim lifecycle (enforced inside the aggregate, not in services)

```
SUBMITTED --pickUp--> UNDER_REVIEW
UNDER_REVIEW --requestInfo--> AWAITING_INFORMATION --provideInfo--> UNDER_REVIEW
UNDER_REVIEW --approve--> APPROVED --settle--> SETTLED
UNDER_REVIEW --reject--> REJECTED
SUBMITTED --withdraw--> WITHDRAWN   (claimant only)
```

Illegal transitions throw a domain exception mapped to `409 Conflict` with a clear problem detail. Business rules to implement:

- First notice of loss is rejected (422) if the policy is not active on the incident date or the product does not match the claim type.
- Approved amount cannot exceed sum insured minus excess.
- Rejection requires a reason code.
- A claimant can only see and act on their own claims; a handler can only act on claims assigned to them; a manager can see everything in their market.

### 5.2 Liability exposure

Outstanding exposure = sum of reserves on open claims (SUBMITTED, UNDER_REVIEW, AWAITING_INFORMATION, APPROVED-not-settled). Report it **per currency**, broken down by market and claim type. If you add a base-currency total, use a clearly labelled static FX table and document it as a simplification.

## 6. API surface (define in `openapi.yaml` first, then implement)

Claimant:
- `POST   /api/v1/claims` — report incident (Idempotency-Key header)
- `GET    /api/v1/claims/mine` — my claims (paged)
- `GET    /api/v1/claims/{id}` — detail incl. timeline and open information requests
- `POST   /api/v1/claims/{id}/information-requests/{requestId}/response`
- `POST   /api/v1/claims/{id}/withdraw`

Staff:
- `GET    /api/v1/claims` — queue with pagination, sort whitelist, filters (status, type, market, assignee, date range, free-text on claim number / claimant name / policy number)
- `POST   /api/v1/claims/{id}/assignment` — pick up (self-assign)
- `POST   /api/v1/claims/{id}/information-requests`
- `PUT    /api/v1/claims/{id}/reserve`
- `POST   /api/v1/claims/{id}/decision` — approve or reject
- `POST   /api/v1/claims/{id}/settlement`
- `GET    /api/v1/workload/me` — my queue counts and ageing
- `GET    /api/v1/workload/team` — per-handler open counts, average time-to-decision, SLA breaches (manager)
- `GET    /api/v1/exposure` — outstanding liability exposure (manager)

Local only:
- `POST   /api/v1/dev/token` — issues a JWT for a seeded user and role (active only under the `local` profile)

Contract rules:
- Errors follow **RFC 9457 Problem Details** everywhere, with a stable `code` field and field-level validation errors.
- Consistent page envelope: `content`, `page`, `size`, `totalElements`, `totalPages`.
- Correct status codes: 201 + `Location` on create, 404, 409, 422, 403. No 200-with-error-body.
- Every schema has examples so Swagger UI is demo-ready.

## 7. Cross-cutting concerns

- **Logging**: structured JSON, correlation ID filter (`X-Correlation-Id` in/out, MDC), propagated into Kafka headers and consumer logs. Never log personal data (names, phone, email) — mask them.
- **Error handling**: one `@RestControllerAdvice`; domain exceptions mapped centrally; no stack traces to clients.
- **Health**: Actuator liveness and readiness groups including DB, Kafka and Redis.
- **Configuration**: 12-factor. Everything environment-specific via env vars with safe defaults in `application.yml`; profiles `local`, `test`. No secrets in the repo.
- **Caching**: cache `exposure` and `workload/team` responses in Redis with a short TTL **and** event-driven eviction when the projection updates. Document the invalidation strategy and why claim detail is not cached.
- **Performance**: indexes for every filter/sort column used by the queue (justify each in the migration), keyset or offset pagination with a max page size, no N+1 (verify with Hibernate statistics in a test), HikariCP sized deliberately.
- **Data**: seed realistic data with a Flyway repeatable migration or a `local`-profile seeder: ~50 policies, ~500 claims across all six markets, both types, all statuses, realistic APAC names and currencies (SGD, HKD, AUD, MYR, THB, IDR).

## 8. Testing strategy

- **Domain unit tests**: every legal and illegal state transition, every business rule, Money arithmetic. Fast, no Spring.
- **Application tests**: use cases with mocked ports.
- **Web slice tests** (`@WebMvcTest`): validation, status codes, problem details, security per role.
- **Integration tests** with Testcontainers: full submit → pick up → request info → respond → approve → settle flow through REST; outbox publishes to Kafka; projection updates exposure; duplicate event is ignored; concurrent pick-up yields one 409.
- **Architecture tests**: ArchUnit layering and module-boundary rules.
- **Coverage**: JaCoCo gate at 80% line coverage on `domain` and `application` packages. Coverage must come from meaningful assertions, not getters.
- **Performance**: `perf/claims-load.js` (k6), 50 virtual users on list and detail, thresholds `p(95)<300`. Document how to run it and the results you observed.

`./mvnw verify` must run everything green.

## 9. Repository layout and deliverables

```
/backend            Spring Boot service
/frontend           Angular app (later phase)
/perf               k6 scripts
/docs
  architecture.md   C4 context + container + component diagrams (Mermaid), request and event flows
  adr/              0001-modular-monolith.md, 0002-rest-vs-kafka.md, 0003-transactional-outbox.md,
                    0004-postgres.md, 0005-contract-first.md, 0006-caching-strategy.md, 0007-auth-approach.md
  events.md         event catalogue and envelope schema
  assumptions.md    every assumption made
  ai-journal.md     template only (see section 11)
  next-steps.md     what was deliberately left out and what comes next, ranked
docker-compose.yml  postgres, kafka, redis, claims-service, (frontend), kafka-ui (optional)
Makefile            up, down, test, perf, logs
README.md           one-command start, URLs, demo users and tokens, demo script
```

`docker compose up` must bring the whole stack up healthy (healthchecks + `depends_on: condition: service_healthy`). The README must let someone with only Docker installed run and demo the system in under five minutes.

## 10. Scope and priorities

The time budget is tight (target 2–3 focused hours of generation and review, hard stop at 5). Prioritise ruthlessly:

**Must**: contract, domain + state machine, persistence + migrations, claimant and handler core flows, problem details, outbox + one consumer (exposure projection), security by role, tests listed above, compose, README, ADRs.
**Should**: workload/team metrics, Redis caching with eviction, notification consumer, DLT, k6 script.
**Could**: Angular frontend (claimant: report + track + respond; staff: queue + claim detail + actions; manager: exposure dashboard), SSE for live status updates.
**Won't (document in next-steps.md)**: document binary storage, real email/SMS, payments integration, fraud scoring, multi-language UI, real identity provider.

A well-built backend with a partial frontend beats a rushed attempt at both.

## 11. How we work together (process rules)

Work in **phases**. At the end of each phase: stop, summarise what you built, list decisions and assumptions, propose a conventional commit message (`feat:`, `test:`, `docs:`, `chore:`), and wait for my "go".

- **Phase 0 — Design (no code).** Domain model + ER diagram, state machine diagram, module map, REST vs Kafka split, event catalogue, list of ADR titles with one-line decisions, risks. Wait for approval.
- **Phase 1 — Skeleton.** Maven project, packages, `openapi.yaml`, code generation wired, compose file with Postgres/Kafka/Redis, health endpoint, ArchUnit test, CI-ready `./mvnw verify`.
- **Phase 2 — Domain.** Aggregates, value objects, state machine, domain events, unit tests.
- **Phase 3 — Persistence.** Flyway migrations, JPA adapters, seed data, repository integration tests.
- **Phase 4 — API + security.** Controllers, use cases, problem details, JWT roles and ownership checks, web slice tests.
- **Phase 5 — Events.** Outbox + relay, Kafka producer, idempotent consumers, DLT, workload/exposure projection, integration tests.
- **Phase 6 — Caching, observability, performance.** Redis with eviction, correlation IDs, JSON logs, k6 run, index tuning.
- **Phase 7 — Docs.** README, architecture.md, ADRs, events.md, next-steps.md.
- **Phase 8 — Angular** (only if I say go).

Code standards:
- Constructor injection only; no field injection. No Lombok in the domain; records for DTOs and value objects.
- Inject `java.time.Clock`; never call `now()` directly in domain logic.
- No business logic in controllers or JPA entities. No `Optional` as fields or parameters. No catching `Exception` broadly.
- Small classes, intention-revealing names, no commented-out code, no TODOs without an entry in `next-steps.md`.
- Every public use case has a test. Every bug you find gets a test first.

`docs/ai-journal.md`: create only the template (columns: timestamp, what I asked, what the AI proposed, accepted / challenged / overrode, reasoning). I will fill it in myself. Do not write entries on my behalf.

Start with **Phase 0** now. Do not write any code until I approve the design.
