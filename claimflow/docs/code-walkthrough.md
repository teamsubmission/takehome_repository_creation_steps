# Code walkthrough (beginner's guide)

This guide is for someone opening the code for the first time. It covers:
- where things are
- how one click travels through the system
- the handful of ideas that explain most design choices

Every file named here also has a comment at the top explaining itself.

---

## 1. The big picture in one minute

```
 Browser (Angular, :4200)
     │  HTTPS + JSON, "Authorization: Bearer <JWT>"
     ▼
 claims-service (Spring Boot, :8080)  ── one Java application, four modules:
     claims        the claims themselves: the source of truth
     policy        read-only policy data the claims module checks against
     workload      dashboards (built from events, cached in Redis)
     notification  messages to the claimant (built from events)
     │                         │                      │
     ▼                         ▼                      ▼
 PostgreSQL               Kafka topic             Redis
 (all tables)        claims.claim-events.v1      (dashboard cache)
```

- **Synchronous part:** a user action changes a claim in Postgres and gets an immediate answer.
- **Asynchronous part:** the same change also produces an **event** such as `ClaimApproved`. The event travels through Kafka to the dashboards and notifications a moment later.

---

## 2. Where to start reading

Read these in order. Each is short, and each comment says what to read next.

| # | File | What you learn |
|---|------|----------------|
| 1 | `contract/openapi.yaml` | Every URL, request and response. The Java interfaces and the TypeScript client are **generated** from it. |
| 2 | `backend/.../claims/domain/ClaimStatus.java` | The claim's statuses and allowed moves, drawn as a diagram |
| 3 | `backend/.../claims/domain/Claim.java` | **All** business rules for a claim |
| 4 | `backend/.../claims/application/SubmitClaimUseCase.java` | How a use case directs the work: load → domain → save |
| 5 | `backend/.../claims/api/ClaimantController.java` | How HTTP reaches the use case |
| 6 | `backend/.../claims/infrastructure/persistence/JpaClaimRepository.java` | Saving, optimistic locking, the outbox |
| 7 | `backend/.../shared/messaging/package-info.java` | The event pipeline, in order |
| 8 | `backend/.../workload/application/ProjectClaimEventUseCase.java` | How dashboards are fed by events |
| 9 | `backend/.../shared/security/SecurityConfig.java` | Who may call what |
| 10 | `frontend/src/app/app.routes.ts` → `features/claims/claim-detail.ts` | The UI side |

(`backend/...` is short for `backend/src/main/java/com/claimflow`.)

---

## 3. Folder layout: the four layers

Every backend module (`claims`, `policy`, `workload`, `notification`) has the same folders:

```
claims/
  api/             HTTP controllers: translate JSON <-> Java, no rules
  application/     use cases: one class per user action, opens the DB transaction
    port/          interfaces the use cases need ("save a claim"), no SQL here
  domain/          business rules in plain Java: no Spring, no database
  infrastructure/  the technical side: JPA/SQL, Kafka listeners, implements the ports
```

The rule is that **dependencies point inwards**: api → application → domain ← infrastructure. The domain knows nothing about databases or HTTP, which is why `ClaimTest` can check every business rule in milliseconds without a database. `ArchitectureTest` fails the build if someone breaks this rule, for example by importing JPA into the domain.

---

## 4. Follow one click: "Approve claim"

The handler Daniel clicks **Approve SGD 5,000** on the claim page.

**Browser**
1. `claim-detail.ts` → `decide()` calls `handling.decideClaim(id, {outcome: 'APPROVED', amount: 5000})`. That function was generated from `openapi.yaml`.
2. `http.interceptors.ts` adds `Authorization: Bearer <Daniel's JWT>` and an `X-Correlation-Id`.
3. In Docker, nginx forwards `/api/...` to the backend. In development, the Angular dev-server proxy does the same.

**Backend, synchronous**

4. **Spring Security** (`SecurityConfig`) checks the JWT signature and expiry, and the rule "POST `/claims/*/decision` requires role HANDLER". If either check fails, the response is 401 or 403.
5. **Bean Validation** checks the JSON against the contract (`amount ≥ 0.01`, and so on). If it fails, the response is 400.
6. `HandlingController.decideClaim` builds an `Actor` (Daniel's id, role and market) with `CurrentActor`, then calls `DecideClaimUseCase`.
7. `DecideClaimUseCase` starts a **transaction** and loads the claim with `ClaimLoader`. If Daniel may not see the claim, the response is 404.
8. `Claim.approve(...)`, the domain, checks in this order:
   - Is Daniel the assigned handler? If not: 403 `NOT_ASSIGNED_HANDLER`
   - Is the claim `UNDER_REVIEW`? If not: 409 `CLAIM_ILLEGAL_TRANSITION`
   - Is 5,000 ≤ sum insured − excess? If not: 422 `AMOUNT_EXCEEDS_COVER`

   If all checks pass, it sets the status to `APPROVED`, adds a row to the audit trail, sets the reserve to 5,000, and raises the event `ClaimApproved`.
9. `JpaClaimRepository.save` writes the claim with an optimistic-lock version check. In the **same transaction** it inserts the `ClaimApproved` event into `outbox_event`. Then the transaction commits.
10. `ClaimApiMapper` converts the claim to the `ClaimDetail` JSON, including `allowedActions: ["SETTLE"]`. The browser shows the new status and a **Settle** button right away.

**Backend, asynchronous (a few hundred milliseconds later)**

11. `OutboxRelay` (every 250 ms) finds the unsent row and publishes it to Kafka with the claim id as the key, then marks the row as sent.
12. Two independent Kafka consumers each receive the event:
    - `WorkloadProjectionListener` → `ProjectClaimEventUseCase` updates the claim's row in `claim_projection`. After the commit it clears the Redis dashboard cache, so Grace's exposure dashboard shows the change.
    - `NotificationListener` → creates "Good news: your claim … has been approved for SGD 5,000.00". Tan sees it in their Updates feed.

    Both consumers skip duplicates through `processed_event` (`ClaimEventConsumer`).

If anything throws along the way, `ApiExceptionHandler` turns it into a JSON "problem details" response that includes the `correlationId`. The UI shows it in a toast as "(ref 1a2b3c4d)".

---

## 5. Seven ideas that explain most of the design

| Idea | One-line explanation | Where |
|------|----------------------|-------|
| **Contract-first API** | The API is designed in `openapi.yaml` first. Java and TypeScript are generated from it, so they can't disagree. | `contract/openapi.yaml`, `pom.xml` (openapi-generator), `frontend/src/app/api/generated` |
| **Rules in the domain** | All "may this happen?" logic lives in `Claim`. The UI asks the server via `allowedActions`. | `Claim.java`, `claim-detail.ts` |
| **Optimistic locking** | Each claim row has a `version`. If two people save at once, the second gets 409 "reload and try again". | `ClaimEntity` (`@Version`), `JpaClaimRepository` |
| **Transactional outbox** | Events are saved in the same DB transaction as the change, then relayed to Kafka. They are never lost and never sent for a rolled-back change. | `OutboxWriter`, `OutboxRelay` |
| **Idempotency** | Doing the same thing twice has the same effect as doing it once. This applies to both submit retries (Idempotency-Key header) and duplicate Kafka deliveries (`processed_event`). | `SubmitClaimUseCase`, `ClaimEventConsumer` |
| **Read model / projection** | Dashboards read a flat table built from events (and cached), not the claim tables. They may be a moment behind, which is why they show `asOf`. | `workload` module |
| **Problem details** | Every error has the same JSON shape with a stable `code` and a `correlationId`. | `ApiExceptionHandler` |

---

## 6. Glossary

- **Aggregate (root):** a group of objects changed together through one entry point. Here that's a `Claim` with its history.
- **Use case:** one user action, for example `PickUpClaimUseCase`.
- **Port / adapter:** a port is an interface the application needs (`ClaimRepository`); an adapter is its implementation (`JpaClaimRepository`).
- **DTO:** a data transfer object, meaning the JSON shape of a request or response (generated, e.g. `ClaimDetail`).
- **Reserve:** money set aside for a claim. The total reserve of open claims is the **exposure**.
- **Excess:** the part of a loss the policyholder pays themselves. The most a claim can pay is the sum insured minus the excess.
- **SLA:** the target to decide a claim within 14 days. The dashboards count breaches.
- **JWT:** a signed token that says who you are and what role you have.
- **Correlation id:** a random id per request, written in every log line. Use it to find all logs for one action.
- **DLT (dead-letter topic):** where Kafka messages go after repeated processing failures, for a human to inspect.
- **Flyway:** runs the SQL files in `db/migration` in order on startup, so every database has the same schema.

---

## 7. Try it yourself

```bash
docker compose up -d        # start everything
make demo                   # one claim through its whole life, printing every request/response
make logs                   # follow backend logs (JSON). Grep for a correlationId from an error
make test                   # 125 fast tests, no Docker needed
make verify                 # + 8 integration tests against real Postgres, Kafka and Redis
```

**A good first exercise:** add a rule such as "a claim cannot be approved for less than 1.00".
1. Add a failing test in `ClaimTest`.
2. Add the check in `Claim.approve`.
3. Watch the API return 422 with your new code.

You won't need to touch the controller, the UI or the database.
