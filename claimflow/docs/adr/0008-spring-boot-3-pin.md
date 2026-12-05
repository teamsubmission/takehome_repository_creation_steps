# ADR 0008 — Spring Boot 3.5 pinned despite end of OSS support

**Status:** Accepted (known upgrade item)

The build prompt fixed Spring Boot 3.x. Spring Boot 3.5's open-source support ended on 2026-06-30. Boot 4.1 (supported to July 2027) still runs on Java 17.

**Decision:** stay on 3.5.16 for this assessment, as the project owner chose. It has the most mature tooling for openapi-generator, springdoc and Testcontainers, so the build risk is lowest.

**Consequence:** a real deployment needs either a commercial support subscription for 3.5 or an upgrade to 4.x. Expected upgrade work:
- Jackson 3 package moves (the event codec and Redis serializers)
- modular starters
- Testcontainers 2
- `useSpringBoot4` in the generator

This is at the top of next-steps.
