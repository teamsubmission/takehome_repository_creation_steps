/**
 * <b>application layer</b>: one class per thing a user can do ("use case"): submit, pick up, request
 * information, decide, and so on. Each one opens a transaction, loads the claim, calls the domain, and
 * saves the result. It talks to the database only through the interfaces in {@code port}.
 */
package com.claimflow.claims.application;
