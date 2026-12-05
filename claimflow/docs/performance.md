# Performance results

**Target from the brief:** p95 under 300 ms at 50 concurrent users.

**Result:** every endpoint, reads and writes, is under **31 ms p95 at 50 users**. At 400 users (8× the target) every endpoint is still under 145 ms p95, with no errors, and the API used less than a third of its CPU.

## How to run it yourself

The stack must be running (`make up`). k6 runs in Docker, so nothing needs installing.

```bash
make perf-full MODE=baseline   # 1 user, no waits: pure response time        (~1 min)
make perf-full                 # 50 users, realistic mix, 60 s (the target)  (~1 min)
make perf-full MODE=stress     # ramps 50 -> 100 -> 200 -> 400 users          (~3.5 min)
make perf                      # original quick test: queue list + claim detail only
```

The script is `perf/full-load.js`. Each request is tagged with its endpoint, so the k6 summary prints `avg / med / p90 / p95 / p99 / max` per endpoint.

**How to read the numbers:**
- **p95 = 20 ms** means 95 out of 100 requests finished in 20 ms or less.
- **p99** is the slowest 1 in 100.
- **med** (p50) is the typical request.

## What the test does

Users are split the way a claims team would really use the system.

| Share | Who | Actions per iteration |
|---|---|---|
| 60% | Handlers | search the queue (random status filter and sort, 20 per page) → open a claim → "my workload" |
| 10% | Managers | exposure dashboard → team workload dashboard (Redis-cached) |
| 20% | Claimants | my claims → my policies → my updates feed |
| 10% | Full write lifecycle | **submit → pick up → change reserve → approve → settle**: five database transactions, each also writing an event that goes to Kafka and the projections |

Users pause 0.2–1 s between actions ("think time"), the way people do. Baseline mode has no pauses.

## Results

Test machine:
- Apple M3 laptop
- Docker via Colima, limited to **4 CPUs and 5 GB RAM** for everything: Postgres, Kafka, Redis, the API, nginx **and the k6 load generator itself**
- Data: 500 seeded claims, growing to about 4,100 during the tests

Measured 2026-12-05.

### 1. Baseline: one user, no contention

| Endpoint | median | p95 | p99 |
|---|---:|---:|---:|
| Claim detail | 2.5 ms | 5.3 ms | 7.3 ms |
| Queue list (search, page of 20) | 2.7 ms | 6.9 ms | 10.2 ms |
| My workload | 1.5 ms | 3.7 ms | 7.9 ms |
| Exposure dashboard | 1.8 ms | 6.7 ms | 31.9 ms |
| Team workload dashboard | 1.6 ms | 6.3 ms | 41.0 ms |
| My claims / policies / notifications | 1.2–2.4 ms | 3.5–5.0 ms | 7–30 ms |
| Submit claim | 14.6 ms | 47.8 ms | 54.1 ms |
| Pick up / reserve / approve / settle | 8.6–10.8 ms | 37–64 ms | 62–366 ms* |

\* The baseline runs right after the backend's last restart, so the first write requests include Java warm-up (JIT compilation). Under load, once the JVM is warm, writes are actually *faster*; see the next table.

### 2. Load: 50 concurrent users for 60 s (the brief's target)

8,807 requests at 144 requests/s. **0 errors**; all 13 thresholds passed.

| Endpoint | median | p95 | p99 | target |
|---|---:|---:|---:|:-:|
| Queue list | 3.5 ms | 30.1 ms | 123 ms | ✅ |
| Claim detail | 2.2 ms | 9.6 ms | 70 ms | ✅ |
| My workload | 1.9 ms | 10.5 ms | 20 ms | ✅ |
| Exposure dashboard | 4.0 ms | 13.0 ms | 65 ms | ✅ |
| Team workload dashboard | 4.3 ms | 22.0 ms | 272 ms | ✅ |
| My claims | 3.4 ms | 22.8 ms | 67 ms | ✅ |
| My policies | 2.8 ms | 17.1 ms | 121 ms | ✅ |
| My notifications | 1.8 ms | 10.5 ms | 73 ms | ✅ |
| Submit claim | 7.7 ms | 27.8 ms | 103 ms | ✅ |
| Pick up | 4.4 ms | 10.7 ms | 24 ms | ✅ |
| Change reserve | 5.2 ms | 14.9 ms | 30 ms | ✅ |
| Approve | 5.6 ms | 15.7 ms | 137 ms | ✅ |
| Settle | 5.4 ms | 20.3 ms | 47 ms | ✅ |

**Peak resource use during the run:**
- **API:** 91% CPU (out of 400%), 589 MB memory
- **Postgres:** 9% CPU, 95 MB
- **Kafka:** 8% CPU, 398 MB
- **Redis:** 2% CPU, 4 MB

### 3. Stress: ramp to 400 users (8× the target)

100,906 requests over 3.5 minutes. **0 errors.** The figures below are measured during each 30-second hold period.

| Users | Throughput | Reads p50 / p95 / p99 | Writes p50 / p95 / p99 | API CPU | Postgres CPU |
|---:|---:|---|---|---:|---:|
| 50 | 147 req/s | 1.5 / 9 / 27 ms | 3.7 / 14 / 41 ms | 44% | 8% |
| 100 | 290 req/s | 1.4 / 24 / 143 ms | 3.3 / 33 / 193 ms | 67% | 28% |
| 200 | 558 req/s | 1.1 / 9 / 866 ms | 2.4 / 14 / 587 ms | 59% | 38% |
| 400 | **1,115 req/s** | 2.6 / 83 / 246 ms | 4.3 / 91 / 218 ms | 112% | 66% |

(CPU % is out of 400%, since there are 4 cores.)

**p95 per endpoint at each stage (ms):**

| Endpoint | 50 | 100 | 200 | 400 |
|---|---:|---:|---:|---:|
| Queue list | 9 | 26 | 9 | 110 |
| Claim detail | 8 | 24 | 8 | 79 |
| My workload | 7 | 22 | 9 | 60 |
| Exposure | 7 | 37 | 23 | 99 |
| Team workload | 16 | 30 | 11 | 144 |
| My claims | 30 | 24 | 9 | 133 |
| My policies | 10 | 11 | 11 | 72 |
| My notifications | 13 | 22 | 6 | 62 |
| Submit | 15 | 40 | 16 | 104 |
| Pick up | 13 | 27 | 13 | 84 |
| Change reserve | 8 | 33 | 19 | 91 |
| Approve | 22 | 31 | 14 | 90 |
| Settle | 13 | 25 | 10 | 82 |

**Event pipeline under stress:**
- The tests produced 19,996 events.
- After the run, **0** were waiting in the outbox.
- Both consumers had processed every event (39,992 = 2 × 19,996).
- The dashboard projection held exactly one row per claim (4,097 = 4,097).

## What the numbers tell us

1. **The target is met with a wide margin.** The worst p95 at 50 users is 30 ms, about 10× under the 300 ms budget.
2. **The system hadn't reached its limit at 400 users.** Throughput grew in step with users (147 → 1,115 req/s), and the API used at most about 28% of its 4 cores. The limit on this laptop is the shared 4-CPU VM, which also runs k6 and Kafka. To find the true ceiling, run the API on its own machine with k6 on another.
3. **Why reads are fast:**
   - The queue takes **at most 2 SQL statements** (one for the page, one for the count), whatever the page size. `QueryPerformanceIT` enforces this.
   - It is backed by indexes on `(market, status, reported_at)` and `(assigned_handler_id, status)`.
   - Dashboards read a small pre-aggregated table (`claim_projection`) rather than the claim tables.
4. **Why writes are fast:** each command is one short transaction: load the claim, an UPDATE with the version check, and a few INSERTs (audit row and outbox row). Kafka is not on the request path; the outbox relay sends events afterwards.
5. **The database connection pool was not a bottleneck.**
   - Requests waiting for a connection: 0
   - Connection timeouts: 0
   - Slowest wait for a connection: 3 ms
   - The pool size of 20 is ample at this load.
6. **Java garbage collection was not a factor:** 236 short pauses averaging 9 ms, with no full GCs.

## Caveats and tuning ideas (not done)

- **Occasional slow requests (p99).** At 200 users, 1 request in 100 took up to about 0.9 s, while p95 stayed at 9–14 ms. The connection pool and GC data above rule out both as causes. The likely cause is CPU contention inside the shared VM: k6, Kafka and the API compete for the same 4 cores. Measuring on separate machines would confirm it.
- **Dashboard cache hit rate under write load is about 31%** (Redis: 1,600 hits, 3,500 misses). Every claim event clears the exposure and team caches, and in these tests 10% of users write continuously. Dashboards are still fast because the projection is small. If dashboards become heavy at scale, there are two options:
  - Clear at most once a second (debounced eviction).
  - Accept the 30-second TTL as the only refresh and drop event-driven eviction.

  Both trade freshness for hit rate.
- **Spring's own cache metrics read 0** because statistics aren't enabled on the Redis cache manager (`RedisCacheManager.builder(...).enableStatistics()`). Use `redis-cli info stats` meanwhile.
- These are laptop numbers. Production would add TLS, a load balancer and network latency between services. Expect a few milliseconds more per request, with the same overall shape.
