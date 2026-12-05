# ADR 0005 — Contract-first API

**Status:** Accepted

`contract/openapi.yaml` (OpenAPI 3.1) is the single source of truth for the frontend–backend contract, and the API owner defines it.

- **Backend:** `openapi-generator-maven-plugin` generates Spring interfaces and DTOs at build time (`interfaceOnly`). Controllers `implement` them, so a contract change that the code doesn't satisfy fails compilation. Bean Validation constraints come from the schema.
- **Frontend:** the same file generates the Angular client (`npm run generate:api`), so request and response types are compiler-checked in the UI too.
- **Swagger UI** serves the contract file itself (`/openapi.yaml`), not a reflection of the code.
- **Errors** are RFC 9457 problem details with a stable `code`, so clients branch on codes, not message text.
- **Behaviour in the contract:** `ClaimDetail.allowedActions` tells the UI what the current user may do. Lifecycle rules live only in the aggregate, not duplicated in TypeScript.

Trade-off: generated DTOs are mutable POJOs, not records. They stay at the API edge (an ArchUnit rule stops them leaking inward) and MapStruct maps them from domain types.
