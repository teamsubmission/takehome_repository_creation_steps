/**
 * The <b>workload</b> module: manager and handler dashboards (my queue, team workload, SLA breaches,
 * outstanding exposure per currency).
 *
 * <p>It does NOT read the claims tables. It builds its own table, {@code claim_projection}, from the claim
 * events it receives over Kafka ({@code infrastructure.WorkloadProjectionListener} →
 * {@code application.ProjectClaimEventUseCase}). Expensive totals are cached in Redis
 * ({@code application.CachedWorkloadQueries}). Dashboards may lag the claim by a fraction of a second;
 * every response carries an {@code asOf} time.
 */
package com.claimflow.workload;
