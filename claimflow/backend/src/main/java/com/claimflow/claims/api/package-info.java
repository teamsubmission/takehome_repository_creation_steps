/**
 * <b>api layer</b> (the "driving adapter"): REST controllers. They implement the interfaces generated
 * from {@code contract/openapi.yaml}, find out who is calling, call a use case, and map the result
 * to the API's JSON classes (MapStruct, {@code ClaimApiMapper}). No business logic here.
 */
package com.claimflow.claims.api;
