/**
 * Demo data for the "local" profile only. It creates about 500 claims by calling the real domain
 * methods (submit, pick up, approve, ...), so the seeded data obeys every rule and its events flow through
 * Kafka into the dashboards like real traffic.
 */
package com.claimflow.claims.infrastructure.seed;
