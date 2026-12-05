# ADR 0006 — Caching strategy

**Status:** Accepted

**Cached in Redis:** `GET /exposure` and `GET /workload/team`, keyed by market scope (`SG` … `ID`, `APAC`).
- These are aggregate queries over the projection, read by many managers, and naturally eventually consistent.
- **Invalidation:** `ProjectClaimEventUseCase` clears both caches in an `afterCommit` hook, so a concurrent reader can't re-cache pre-commit data. A **30 s TTL** is the safety net if an eviction is ever lost, for example during a Redis blip.
- **Serialization:** typed JSON per cache, with no polymorphic type metadata in Redis.
- The cached methods sit in their own bean (`CachedWorkloadQueries`) because `@Cacheable` works through a proxy. Self-invocation would silently bypass it.

**Not cached:**
- **Claim detail:** needs read-your-writes after every action, and it's a primary-key lookup. Caching would add invalidation risk for no measurable gain.
- **Staff queue:** the filter combinations make the hit rate poor, and indexed queries already meet the p95 target.
- **My workload:** per-handler, cheap, and handlers expect it to reflect what they just did.

**Failure mode:** if Redis is down, reads fail over to errors rather than serving stale data. A cache-error handler that falls through to the database is in next-steps.
