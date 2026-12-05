package com.claimflow.shared.security;

import com.claimflow.shared.web.Problems;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/** 401/403 raised by the security filter chain use the same problem-details shape as everything else. */
@Component
public class ProblemSecurityHandlers {

    private final ObjectMapper mapper;

    public ProblemSecurityHandlers(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    AuthenticationEntryPoint entryPoint() {
        return (request, response, ex) -> write(response, Problems.of(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED",
                "Unauthenticated", "A valid bearer token is required"));
    }

    AccessDeniedHandler accessDeniedHandler() {
        return (request, response, ex) -> write(response, Problems.of(HttpStatus.FORBIDDEN, "ROLE_NOT_PERMITTED",
                "Forbidden", "Your role does not allow this operation"));
    }

    private void write(HttpServletResponse response, ProblemDetail problem) throws IOException {
        response.setStatus(problem.getStatus());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        mapper.writeValue(response.getOutputStream(), problem);
    }
}
