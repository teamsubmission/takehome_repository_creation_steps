package com.claimflow.workload.api;

import com.claimflow.shared.security.CorsConfig;
import com.claimflow.shared.security.CurrentActor;
import com.claimflow.shared.security.ProblemSecurityHandlers;
import com.claimflow.shared.security.SecurityConfig;
import com.claimflow.shared.web.ApiExceptionHandler;
import com.claimflow.workload.application.ExposureView;
import com.claimflow.workload.application.GetExposureUseCase;
import com.claimflow.workload.application.GetMyWorkloadUseCase;
import com.claimflow.workload.application.GetTeamWorkloadUseCase;
import com.claimflow.workload.application.MyWorkloadView;
import com.claimflow.workload.application.TeamWorkloadView;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = WorkloadController.class)
@Import({SecurityConfig.class, ProblemSecurityHandlers.class, CorsConfig.class, CurrentActor.class,
        ApiExceptionHandler.class, WorkloadApiMapperImpl.class})
class WorkloadApiWebTest {

    static final Instant AS_OF = Instant.parse("2026-12-01T00:00:00Z");

    @Autowired
    MockMvc mvc;
    @MockitoBean
    JwtDecoder jwtDecoder;
    @MockitoBean
    GetMyWorkloadUseCase myWorkload;
    @MockitoBean
    GetTeamWorkloadUseCase teamWorkload;
    @MockitoBean
    GetExposureUseCase exposure;

    static JwtRequestPostProcessor as(String role, String market) {
        return jwt().jwt(j -> {
                    j.subject(UUID.randomUUID().toString()).claim("roles", List.of(role));
                    if (market != null) {
                        j.claim("market", market);
                    }
                })
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @Test
    void exposureIsReportedPerCurrencyForManagers() throws Exception {
        when(exposure.handle(any())).thenReturn(new ExposureView("APAC", AS_OF, List.of(
                new ExposureView.CurrencyExposure("SGD", new BigDecimal("1500.00"), 2, List.of(
                        new ExposureView.Line("SG", "MOTOR", new BigDecimal("1500.00"), 2))))));

        mvc.perform(get("/api/v1/exposure").with(as("MANAGER", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scope").value("APAC"))
                .andExpect(jsonPath("$.currencies[0].currency").value("SGD"))
                .andExpect(jsonPath("$.currencies[0].breakdown[0].type").value("MOTOR"));
        mvc.perform(get("/api/v1/exposure").with(as("HANDLER", "SG"))).andExpect(status().isForbidden());
    }

    @Test
    void handlerSeesOwnWorkloadAndManagerSeesTeam() throws Exception {
        when(myWorkload.handle(any())).thenReturn(new MyWorkloadView(UUID.randomUUID(), AS_OF, 14, 5, 3, 1, 1, 2, 2, 1,
                1, 4));
        when(teamWorkload.handle(any())).thenReturn(new TeamWorkloadView("SG", AS_OF, 14, 4, List.of(
                new TeamWorkloadView.HandlerWorkload(UUID.randomUUID(), "Daniel Ong", "SG", 5, 1, 8, 6.4, 1))));

        mvc.perform(get("/api/v1/workload/me").with(as("HANDLER", "SG")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ageing.over14Days").value(1))
                .andExpect(jsonPath("$.unassignedInMarket").value(4));
        mvc.perform(get("/api/v1/workload/team").with(as("MANAGER", "SG")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.handlers[0].averageDaysToDecision").value(6.4));
        mvc.perform(get("/api/v1/workload/team").with(as("HANDLER", "SG"))).andExpect(status().isForbidden());
    }
}
