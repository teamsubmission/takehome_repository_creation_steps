# ADR 0004 — PostgreSQL, Flyway-owned schema

**Status:** Accepted

- **Relational integrity for money and lifecycle:** `numeric(19,4)` for amounts, check constraints on statuses and amounts, and a partial unique index guaranteeing at most one open information request per claim, as a backstop to the aggregate rule.
- **`jsonb`** for the outbox envelope. **`pg_trgm`** GIN indexes for the queue's "contains" search over claim number, policy number and claimant name.
- **`FOR UPDATE SKIP LOCKED`** makes the outbox relay safe with multiple instances.
- **Flyway owns the schema.** Hibernate runs with `ddl-auto=validate`. Every index in `V2__claims.sql` and `V4__workload.sql` has a comment saying which query it serves.
- Local and demo reference data live in `db/seed`, which only the `local` and `test` profiles load.
