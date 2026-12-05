/**
 * The <b>policy</b> module: read-only policy data (who is insured, for what, up to how much, between which
 * dates). The claims module asks it for a policy through {@code application.PolicyDirectory}; it never reads
 * policy tables directly. In a real insurer this data would come from the policy administration system.
 */
package com.claimflow.policy;
