package com.claimflow.shared.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Who may call which URL.
 *
 * <h2>How login works here</h2>
 * Every API call carries a header {@code Authorization: Bearer <JWT>}. A JWT is a signed token
 * holding the user id ({@code sub}), their role ({@code roles}: CLAIMANT, HANDLER or MANAGER) and
 * their market ({@code market}, e.g. SG). Spring Security checks the signature and expiry on every
 * request. There is no server-side session ({@code STATELESS}), so any copy of the app can serve
 * any request.
 *
 * <p>Locally, tokens come from the demo login endpoint {@code /api/v1/dev/token} (see
 * {@code DevTokenIssuer}; it only exists in the "local" profile). In production you would set
 * {@code JWT_ISSUER_URI} to a real identity provider such as Keycloak or Entra ID.
 *
 * <h2>Two levels of permission checks</h2>
 * <ol>
 *   <li><b>Here (coarse):</b> "only HANDLERs may POST a decision". The table below; 403 if wrong role.</li>
 *   <li><b>In the domain (fine):</b> "only the handler <i>assigned to this claim</i>", "only
 *       <i>your own</i> claim", "only claims in <i>your market</i>". See {@code Claim}.</li>
 * </ol>
 * Order matters: Spring uses the FIRST matching rule. Anything not listed is denied ({@code denyAll}).
 */
@Configuration
public class SecurityConfig {

    private static final String CLAIMANT = "CLAIMANT";
    private static final String HANDLER = "HANDLER";
    private static final String MANAGER = "MANAGER";

    @Bean
    SecurityFilterChain api(HttpSecurity http, ProblemSecurityHandlers problems) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable) // stateless bearer tokens, no cookies
                .cors(Customizer.withDefaults())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health/**", "/actuator/info", "/actuator/prometheus").permitAll()
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/openapi.yaml", "/v3/api-docs/**").permitAll()
                        .requestMatchers("/api/v1/dev/**").permitAll() // controller only exists in the local profile
                        // Claimant
                        .requestMatchers(HttpMethod.POST, "/api/v1/claims").hasRole(CLAIMANT)
                        .requestMatchers(HttpMethod.GET, "/api/v1/claims/mine").hasRole(CLAIMANT)
                        .requestMatchers(HttpMethod.POST, "/api/v1/claims/*/withdraw").hasRole(CLAIMANT)
                        .requestMatchers(HttpMethod.POST, "/api/v1/claims/*/information-requests/*/response").hasRole(CLAIMANT)
                        .requestMatchers(HttpMethod.GET, "/api/v1/policies/mine", "/api/v1/notifications/mine").hasRole(CLAIMANT)
                        // Staff
                        .requestMatchers(HttpMethod.GET, "/api/v1/claims").hasAnyRole(HANDLER, MANAGER)
                        .requestMatchers(HttpMethod.POST, "/api/v1/claims/*/assignment",
                                "/api/v1/claims/*/information-requests", "/api/v1/claims/*/decision",
                                "/api/v1/claims/*/settlement").hasRole(HANDLER)
                        .requestMatchers(HttpMethod.PUT, "/api/v1/claims/*/reserve").hasRole(HANDLER)
                        .requestMatchers(HttpMethod.GET, "/api/v1/workload/me").hasRole(HANDLER)
                        .requestMatchers(HttpMethod.GET, "/api/v1/workload/team", "/api/v1/exposure").hasRole(MANAGER)
                        // Shared reads (visibility enforced per claim)
                        .requestMatchers(HttpMethod.GET, "/api/v1/claims/**").authenticated()
                        .anyRequest().denyAll())
                .oauth2ResourceServer(rs -> rs
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
                        .authenticationEntryPoint(problems.entryPoint()))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(problems.entryPoint())
                        .accessDeniedHandler(problems.accessDeniedHandler()));
        return http.build();
    }

    /** Reads the token's "roles" claim (e.g. ["HANDLER"]) into Spring roles ("ROLE_HANDLER") for hasRole(...). */
    static JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName(CurrentActor.ROLES_CLAIM);
        roles.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(roles);
        return converter;
    }
}
