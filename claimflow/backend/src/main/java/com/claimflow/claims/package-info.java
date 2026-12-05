/**
 * The <b>claims</b> module: the system of record for claims (reporting, assessment, decision, settlement).
 *
 * <p>Every module has the same four layers ("hexagonal architecture", also called ports and adapters).
 * Dependencies only point inwards, and {@code ArchitectureTest} fails the build if they don't:
 * <pre>
 *   api  ──►  application  ──►  domain   ◄──  infrastructure
 *  (HTTP)     (use cases)      (rules)       (database, Kafka; implements the application's ports)
 * </pre>
 * Start reading at {@code domain/Claim.java}, then {@code application/SubmitClaimUseCase.java},
 * then {@code api/ClaimantController.java}. {@code docs/code-walkthrough.md} follows one request through them.
 */
package com.claimflow.claims;
