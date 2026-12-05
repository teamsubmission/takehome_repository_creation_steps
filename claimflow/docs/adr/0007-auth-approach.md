# ADR 0007 — Authentication and authorisation

**Status:** Accepted

- **Stateless OAuth2 resource server.** Each JWT carries `sub` (user id), `roles` (`CLAIMANT` | `HANDLER` | `MANAGER`) and `market` (absent for the regional manager).
- **Local profile:** an in-memory RSA key pair signs tokens issued by `POST /api/v1/dev/token` for seeded users. No key material is committed. That endpoint and the key only exist when `claimflow.security.dev-tokens.enabled=true`.
- **Production:** set `JWT_ISSUER_URI` to Keycloak or Entra ID. Nothing else changes, because the claims mapping is the same.
- **Two layers of authorisation:**
  1. **Role per endpoint** in one reviewable table (`SecurityConfig`), returning 403.
  2. **Per-claim rules in the domain:** claimants see and act only on their own claims, handlers act only on claims assigned to them, and staff are limited to their market. A claim the caller may not see returns **404, not 403**, so claim ids can't be probed.
- The Angular route guards are UX only. The API never trusts the client.
