# What was left out, and what comes next (ranked)

## Deliberately out of scope
- Document and binary storage (S3 or Blob with virus scanning), real email/SMS delivery, payments integration, fraud scoring, multi-language UI, a real identity provider.

## Next, in priority order
1. **Upgrade to Spring Boot 4.1** (ADR 0008): Jackson 3, modular starters, Testcontainers 2.
2. **Real IdP:** Keycloak in compose plus OIDC code flow with PKCE in Angular. The backend needs config only.
3. **Document upload** for information requests: pre-signed upload URLs, metadata on the claim, malware scan event.
4. **Manager reassignment and workload balancing:** a `ClaimReassigned` event, and auto-assignment by queue rules.
5. **Live updates:** SSE from the projection consumer to the dashboard and the claim detail page, replacing 15 s polling.
6. **Operational hardening:**
   - outbox retention job
   - DLT replay tooling and alert
   - Redis-down fallback (`CacheErrorHandler` falling through to the database)
   - Idempotency-Key expiry (24 h)
   - rate limiting
7. **Optimistic concurrency for humans:** `ETag`/`If-Match` on claim actions, so a handler acting on a stale screen gets 412 rather than overwriting a reserve change they didn't see.
8. **Projection rebuild:** replay the topic from offset 0 (or the outbox) into a fresh projection table, then swap.
9. **High-volume FNOL:** per-market claim-number sequences contend under extreme load. Switch to PostgreSQL sequences (allowing gaps) or pre-allocated blocks.
10. **SLA refinement:** business days per market holiday calendar, with the clock paused while awaiting the claimant.
11. **FX:** a base-currency exposure total from a dated FX rate source (never a static table in production).
12. **Contract tests in CI:** fail if the committed Angular client differs from the one generated from `openapi.yaml`.
13. **Observability:** OpenTelemetry tracing across HTTP → outbox → Kafka → consumer, using the existing correlation id.
