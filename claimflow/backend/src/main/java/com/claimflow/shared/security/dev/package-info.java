/**
 * Demo login for LOCAL DEVELOPMENT ONLY. It issues signed JWTs for the seeded demo users, and the
 * sign-in page's user picker uses it. It is only active when {@code claimflow.security.dev-tokens.enabled=true}
 * (the "local" profile); production validates tokens from a real identity provider ({@code JWT_ISSUER_URI}).
 */
package com.claimflow.shared.security.dev;
