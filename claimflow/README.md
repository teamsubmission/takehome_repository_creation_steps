# ClaimFlow — Motor & Property Claims Platform

A claims platform for six APAC markets. Claimants report incidents, track claims, answer questions and receive decisions. Handlers pick up, assess, decide and settle claims. Managers see team workload and outstanding liability exposure in real time.

**Stack:**
- **Backend:** Java 17, Spring Boot 3.5, PostgreSQL 16, Kafka (KRaft), Redis
- **Frontend:** Angular 22
- **Contract:** OpenAPI 3.1, contract-first

## Run it (only Docker needed)

Step-by-step setup for macOS, Windows and Linux, requirements and troubleshooting: **[runapp.md](runapp.md)**.

Any Docker engine works: Docker Desktop, or on macOS without admin rights
`brew install colima docker docker-compose && colima start --cpu 4 --memory 5`.

```bash
docker compose up --build        # or: make up
```

The first build takes a few minutes. When the `claims-service` health check is green:

| What | URL |
|---|---|
| Web app | http://localhost:4200 |
| API docs (Swagger UI, served from the contract) | http://localhost:8080/swagger-ui.html |
| Health (readiness: DB + Kafka + Redis) | http://localhost:8080/actuator/health/readiness |
| Metrics | http://localhost:8080/actuator/prometheus |
| Kafka UI (optional) | `docker compose --profile tools up -d kafka-ui` → http://localhost:8081 |

On first start the service seeds about 50 policies across SG, HK, AU, MY, TH and ID. It then generates about 500 claims through the domain itself, so their events flow outbox → Kafka → projections. The dashboards fill within a few seconds.

`make reset` wipes the data. The next `make up` re-seeds.

## Demo users
Pick any user on the sign-in page. These are seeded identities; production would use Keycloak or Entra ID.

| Role | Try | What they see |
|---|---|---|
| Claimant | **Tan Wei Ming** (SG), Olivia Bennett (AU) | Own policies and claims, report an incident, answer requests, updates feed |
| Handler | **Daniel Ong**, Farah Ismail (SG); Kelvin Ho (HK)… | Market queue, my workload, pick up / request info / reserve / decide / settle |
| Manager | **Grace Teo** (SG) | SG exposure and team performance |
| Regional manager | **Catherine Yeo** (all markets) | Multi-currency exposure across APAC |

Tokens from the API directly:

```bash
USER_ID=$(curl -s localhost:8080/api/v1/dev/users | jq -r '.[] | select(.name=="Daniel Ong") | .id')
TOKEN=$(curl -s -X POST localhost:8080/api/v1/dev/token -H 'Content-Type: application/json' \
  -d "{\"userId\":\"$USER_ID\"}" | jq -r .accessToken)
curl -s localhost:8080/api/v1/claims?assignee=unassigned -H "Authorization: Bearer $TOKEN" | jq
```

## Five-minute demo script
1. **Tan Wei Ming → Report an incident.** Choose the motor policy, estimate SGD 4,500, submit. The claim is `SUBMITTED` with a formula reserve of 4,500.
2. **Grace Teo → Dashboard.** SGD exposure rose by 4,500 within a second or two: outbox → Kafka → projection → cache eviction. Note the "as of" time.
3. **Daniel Ong → Claims queue → Unassigned.** Open the claim and **Pick up**. In a second tab, **Farah Ismail** tries to pick it up and gets *409 Cannot move … from UNDER_REVIEW*.
4. Daniel **requests information**. Tan sees the request in their updates feed and on the claim, and **answers**.
5. Daniel **updates the reserve** to 5,200, then tries to **approve 100,000**. The result is *422: exceeds sum insured less excess*. He approves 5,000, then **settles**.
6. Tan's feed shows the approval and payment messages. Grace's exposure drops back.
7. **Lapsed-policy rule:** as Tan, submit against `SG-MTR-0901` via Swagger or curl. The result is *422 `POLICY_NOT_ACTIVE`*.

## Develop and test

```bash
make test     # unit, application, web slice and ArchUnit tests (no Docker), JaCoCo gate
make verify   # + Testcontainers integration tests (Postgres, Kafka, Redis)
make demo     # walk one claim through its life via the API, printing input/output
make perf-full                # k6 on all endpoints, reads + writes (MODE=baseline|load|stress)
make perf     # k6: 50 VUs on list + detail, thresholds p95 < 300 ms (stack must be up)
cd frontend && npm test               # Angular unit tests (Vitest)
cd frontend && npm run generate:api   # regenerate the typed client from contract/openapi.yaml
```

Run outside Docker: `docker compose up -d postgres kafka redis`, then `make backend-run` and `make frontend-run`.

## Repository map

```
contract/openapi.yaml   API contract: the source of truth for both tiers
backend/                Spring Boot modular monolith (claims, policy, workload, notification)
frontend/               Angular 22 app (claimant / staff / manager areas)
perf/claims-load.js     k6 load test
docs/
  code-walkthrough.md   START HERE if new: reading order, one click traced end to end, glossary
  performance.md        load-test method and results per endpoint
  architecture.md       C4 diagrams, request and event flows
  adr/                  0001–0008 architecture decisions
  events.md             event envelope and catalogue
  assumptions.md        every assumption made
  next-steps.md         what was left out, ranked
  ai-journal.md         how AI was directed on this build
  design/phase-0-design.md  original design, as approved before coding
```

## Test results
| Suite | Result |
|---|---|
| Unit + application + web slice + ArchUnit (`make test`) | 125 tests passing; domain + application line coverage 98.9% (gate 80%) |
| Angular (Vitest) | 5 tests passing |
| Integration (Testcontainers: real Postgres, Kafka, Redis) | 8 tests passing: full lifecycle, visibility rules, concurrent pick-up race (one 200, one 409), outbox → Kafka → projection with cache eviction, duplicate delivery ignored, poison message → DLT, queue page = 2 SQL statements |
| Performance (`make perf-full`, all 13 endpoints incl. writes) | 50 users: every endpoint **p95 ≤ 31 ms** (target < 300 ms), 0 errors. Stress to 400 users: 1,115 req/s, p95 ≤ 145 ms, 0 errors. Full breakdown in [docs/performance.md](docs/performance.md) |
| API walkthrough (`make demo`) | Full lifecycle SUBMITTED → … → SETTLED plus the 409/422 rule checks, printing every request and response |
