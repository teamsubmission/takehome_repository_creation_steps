/**
 * <b>Ports</b>: interfaces the application layer needs from the outside world ("save a claim",
 * "find an idempotency key"). The {@code infrastructure} layer provides the real implementations; unit
 * tests can provide in-memory fakes. This is what keeps JPA and SQL out of the business code.
 */
package com.claimflow.claims.application.port;
