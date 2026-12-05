# ADR 0001 — Modular monolith

**Status:** Accepted

## Context
Four capabilities: claims lifecycle, policy reference data, workload/exposure reporting, and claimant notifications. The team is small, the domain is still being discovered, and the most important invariant (a claim's state, audit trail and outgoing event must agree) wants a single transactional boundary.

## Decision
One deployable (`claims-service`) with four modules: `claims`, `policy`, `workload` and `notification`. Each is layered `api → application → domain`, with `infrastructure` implementing ports. ArchUnit enforces the boundaries at build time (`ArchitectureTest`):
- `workload` and `notification` depend on **no** other module. They see claims only through the `ClaimEvent` contract arriving over Kafka.
- `claims` uses `policy` only through `PolicyDirectory`, its application API. It never touches policy persistence.
- The domain packages import no Spring, JPA, Jackson or Kafka.
- Modules have no cross-module foreign keys. Claims snapshot the policy details they need at first notice of loss.

## Consequences
- One build, one deploy, one database. Local development and the demo are simple.
- Workload and notification already talk to claims over Kafka, so extracting either into its own service changes deployment, not code.
- Policy is the next extraction candidate: `PolicyDirectory` would become an HTTP client to a policy admin system.
- Trade-off: a fault in one module can take down the process. Acceptable at this stage. Independent scaling isn't needed yet.

## Alternatives rejected
- **Microservices from day one:** distributed transactions or sagas for a lifecycle that fits in one transaction, plus operational cost with no matching benefit yet.
- **Unstructured monolith:** fast to start, but boundaries erode without enforcement.
