package com.claimflow.claims.api;

import com.claimflow.claims.application.ChangeReserveUseCase;
import com.claimflow.claims.application.DecideClaimUseCase;
import com.claimflow.claims.application.GetClaimUseCase;
import com.claimflow.claims.application.ListMyClaimsUseCase;
import com.claimflow.claims.application.PickUpClaimUseCase;
import com.claimflow.claims.application.ProvideInformationUseCase;
import com.claimflow.claims.application.RequestInformationUseCase;
import com.claimflow.claims.application.SearchClaimsUseCase;
import com.claimflow.claims.application.SettleClaimUseCase;
import com.claimflow.claims.application.SubmitClaimUseCase;
import com.claimflow.claims.application.WithdrawClaimUseCase;
import com.claimflow.claims.domain.Claim;
import com.claimflow.claims.domain.ClaimFixtures;
import com.claimflow.shared.application.PageResult;
import com.claimflow.shared.config.ClockConfig;
import com.claimflow.shared.domain.ActionForbiddenException;
import com.claimflow.shared.domain.DomainConflictException;
import com.claimflow.shared.domain.DomainRuleViolationException;
import com.claimflow.shared.domain.ResourceNotFoundException;
import com.claimflow.shared.security.CorsConfig;
import com.claimflow.shared.security.CurrentActor;
import com.claimflow.shared.security.ProblemSecurityHandlers;
import com.claimflow.shared.security.SecurityConfig;
import com.claimflow.shared.web.ApiExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {ClaimantController.class, HandlingController.class, ClaimsController.class})
@Import({SecurityConfig.class, ProblemSecurityHandlers.class, CorsConfig.class, CurrentActor.class,
        ApiExceptionHandler.class, ClaimApiMapperImpl.class, ClockConfig.class})
class ClaimsApiWebTest {

    static final String VALID_CLAIM = """
            {"policyNumber":"SG-MTR-0001","type":"MOTOR","incidentDate":"2026-11-28",
             "description":"Rear-ended at a traffic light","location":"Orchard Road","estimatedLoss":4500}
            """;

    @Autowired
    MockMvc mvc;

    @MockitoBean
    JwtDecoder jwtDecoder;
    @MockitoBean
    SubmitClaimUseCase submit;
    @MockitoBean
    ListMyClaimsUseCase listMine;
    @MockitoBean
    ProvideInformationUseCase provide;
    @MockitoBean
    WithdrawClaimUseCase withdraw;
    @MockitoBean
    GetClaimUseCase getClaim;
    @MockitoBean
    SearchClaimsUseCase search;
    @MockitoBean
    PickUpClaimUseCase pickUp;
    @MockitoBean
    RequestInformationUseCase requestInformation;
    @MockitoBean
    ChangeReserveUseCase changeReserve;
    @MockitoBean
    DecideClaimUseCase decide;
    @MockitoBean
    SettleClaimUseCase settle;

    static JwtRequestPostProcessor as(UUID id, String role) {
        return jwt().jwt(j -> j.subject(id.toString()).claim("roles", List.of(role)).claim("market", "SG"))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    static JwtRequestPostProcessor claimant() {
        return as(ClaimFixtures.CLAIMANT_ID, "CLAIMANT");
    }

    static JwtRequestPostProcessor handler() {
        return as(ClaimFixtures.HANDLER_ID, "HANDLER");
    }

    @Test
    void submitReturns201WithLocationAndDetail() throws Exception {
        Claim claim = ClaimFixtures.submitted();
        when(submit.handle(any())).thenReturn(new SubmitClaimUseCase.Result(claim, false));

        mvc.perform(post("/api/v1/claims").with(claimant()).header("Idempotency-Key", "abc-12345678")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_CLAIM))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/claims/" + claim.getId()))
                .andExpect(header().string("Idempotent-Replayed", "false"))
                .andExpect(header().exists("X-Correlation-Id"))
                .andExpect(jsonPath("$.claimNumber").value("CLM-SG-2026-000123"))
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.reserve.amount").value(4500.00))
                .andExpect(jsonPath("$.reserve.currency").value("SGD"))
                .andExpect(jsonPath("$.allowedActions[0]").value("WITHDRAW"))
                .andExpect(jsonPath("$.timeline[0].toStatus").value("SUBMITTED"));
    }

    @Test
    void unauthenticatedRequestGets401ProblemDetails() throws Exception {
        mvc.perform(post("/api/v1/claims").contentType(MediaType.APPLICATION_JSON).content(VALID_CLAIM))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void wrongRoleIsRejectedByTheFilterChain() throws Exception {
        mvc.perform(post("/api/v1/claims").with(handler()).header("Idempotency-Key", "abc-12345678")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_CLAIM))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ROLE_NOT_PERMITTED"));
        mvc.perform(get("/api/v1/claims").with(claimant()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/claims/{id}/decision", UUID.randomUUID()).with(as(UUID.randomUUID(), "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"APPROVED\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void fieldValidationReturns400WithFieldErrors() throws Exception {
        mvc.perform(post("/api/v1/claims").with(claimant()).header("Idempotency-Key", "abc-12345678")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"policyNumber\":\"SG-MTR-0001\",\"type\":\"MOTOR\",\"incidentDate\":\"2026-11-28\","
                                + "\"description\":\"short\",\"location\":\"x\",\"estimatedLoss\":-1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[*].field").value(hasItem("description")))
                .andExpect(jsonPath("$.errors[*].field").value(hasItem("estimatedLoss")));
    }

    @Test
    void missingIdempotencyKeyAndMalformedJsonAre400() throws Exception {
        mvc.perform(post("/api/v1/claims").with(claimant()).contentType(MediaType.APPLICATION_JSON).content(VALID_CLAIM))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").exists());
        mvc.perform(post("/api/v1/claims").with(claimant()).header("Idempotency-Key", "abc-12345678")
                        .contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void replayedSubmissionIsFlagged() throws Exception {
        when(submit.handle(any())).thenReturn(new SubmitClaimUseCase.Result(ClaimFixtures.submitted(), true));
        mvc.perform(post("/api/v1/claims").with(claimant()).header("Idempotency-Key", "abc-12345678")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_CLAIM))
                .andExpect(header().string("Idempotent-Replayed", "true"));
    }

    @Test
    void domainExceptionsMapToStableStatusAndCode() throws Exception {
        UUID id = UUID.randomUUID();
        when(pickUp.handle(any(), eq(id)))
                .thenThrow(new DomainConflictException("CLAIM_ILLEGAL_TRANSITION", "Cannot move"))
                .thenThrow(new OptimisticLockingFailureException("stale"))
                .thenThrow(new ResourceNotFoundException("CLAIM_NOT_FOUND", "missing"))
                .thenThrow(new ActionForbiddenException("OUT_OF_MARKET", "nope"));

        mvc.perform(post("/api/v1/claims/{id}/assignment", id).with(handler()).header("X-Correlation-Id", "corr-12345678"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CLAIM_ILLEGAL_TRANSITION"))
                .andExpect(jsonPath("$.type").value(startsWith("https://claimflow.dev/problems/claim-illegal")))
                .andExpect(jsonPath("$.correlationId").value("corr-12345678"))
                .andExpect(header().string("X-Correlation-Id", "corr-12345678"));
        mvc.perform(post("/api/v1/claims/{id}/assignment", id).with(handler()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONCURRENT_MODIFICATION"));
        mvc.perform(post("/api/v1/claims/{id}/assignment", id).with(handler()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CLAIM_NOT_FOUND"));
        mvc.perform(post("/api/v1/claims/{id}/assignment", id).with(handler()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("OUT_OF_MARKET"));
    }

    @Test
    void businessRuleViolationIs422() throws Exception {
        UUID id = UUID.randomUUID();
        when(decide.handle(any(), eq(id), any()))
                .thenThrow(new DomainRuleViolationException("AMOUNT_EXCEEDS_COVER", "too much"));
        mvc.perform(post("/api/v1/claims/{id}/decision", id).with(handler()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"outcome\":\"APPROVED\",\"amount\":999999}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("AMOUNT_EXCEEDS_COVER"))
                .andExpect(jsonPath("$.detail").value("too much"));
    }

    @Test
    void queueValidatesSortAndPageSize() throws Exception {
        mvc.perform(get("/api/v1/claims").with(handler()).param("sort", "description,asc"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/claims").with(handler()).param("size", "500"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void queueReturnsPageEnvelope() throws Exception {
        Claim claim = ClaimFixtures.underReview();
        var view = new com.claimflow.claims.application.ClaimSummaryView(claim.getId(), "CLM-SG-2026-000123",
                "SG-MTR-0001", "Tan Wei Ming", claim.getType(), claim.getMarket(), claim.getStatus(),
                claim.getIncidentDate(), claim.getReportedAt(), claim.getAssignedHandlerId(), claim.getReserve());
        when(search.handle(any(), any(), eq(0), eq(20), eq("reportedAt,desc")))
                .thenReturn(new PageResult<>(List.of(view), 0, 20, 1, 1));

        mvc.perform(get("/api/v1/claims").with(handler()).param("status", "UNDER_REVIEW").param("assignee", "me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].claimNumber").value("CLM-SG-2026-000123"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1));
    }

    @Test
    void requestInformationReturns201WithLocation() throws Exception {
        Claim claim = ClaimFixtures.awaitingInformation();
        when(requestInformation.handle(any(), eq(claim.getId()), eq("Photos please")))
                .thenReturn(new RequestInformationUseCase.Result(claim,
                        claim.informationRequest(ClaimFixtures.REQUEST_ID)));
        mvc.perform(post("/api/v1/claims/{id}/information-requests", claim.getId()).with(handler())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"Photos please\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/claims/" + claim.getId()
                        + "/information-requests/" + ClaimFixtures.REQUEST_ID))
                .andExpect(jsonPath("$.status").value("OPEN"));
    }

    @Test
    void reserveAndDetailEndpointsRoundTrip() throws Exception {
        Claim claim = ClaimFixtures.underReview();
        when(changeReserve.handle(any(), eq(claim.getId()), any(), eq("Quote"))).thenReturn(claim);
        when(getClaim.handle(any(), eq(claim.getId()))).thenReturn(claim);

        mvc.perform(put("/api/v1/claims/{id}/reserve", claim.getId()).with(handler())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":5000,\"reason\":\"Quote\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/claims/{id}", claim.getId()).with(handler()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignedHandlerId").value(ClaimFixtures.HANDLER_ID.toString()))
                .andExpect(jsonPath("$.allowedActions.length()").value(3));
    }
}
