package com.claimflow.claims.application;

import com.claimflow.claims.application.port.ClaimRepository;
import com.claimflow.claims.application.port.IdempotencyKeyStore;
import com.claimflow.claims.domain.Claim;
import com.claimflow.claims.domain.ClaimFixtures;
import com.claimflow.claims.domain.ClaimNumber;
import com.claimflow.claims.domain.ClaimStatus;
import com.claimflow.policy.application.PolicyDirectory;
import com.claimflow.policy.domain.Policy;
import com.claimflow.policy.domain.PolicyStatus;
import com.claimflow.shared.domain.ActionForbiddenException;
import com.claimflow.shared.domain.DomainException;
import com.claimflow.shared.domain.DomainRuleViolationException;
import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.ProductType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static com.claimflow.claims.domain.ClaimFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SubmitClaimUseCaseTest {

    @Mock
    ClaimRepository claims;
    @Mock
    IdempotencyKeyStore keys;
    @Mock
    PolicyDirectory policies;

    SubmitClaimUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new SubmitClaimUseCase(claims, keys, policies, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static Policy policy(UUID holder) {
        return new Policy(POLICY_ID, "SG-MTR-0001", holder, "Tan Wei Ming", ProductType.MOTOR, Market.SG,
                sgd("80000"), sgd("600"), LocalDate.parse("2026-01-01"), LocalDate.parse("2026-12-31"),
                PolicyStatus.ACTIVE);
    }

    private static SubmitClaimCommand command(String estimate) {
        return new SubmitClaimCommand(claimant(), "key-12345678", "SG-MTR-0001", ProductType.MOTOR,
                LocalDate.parse("2026-11-28"), "Rear-ended at lights", "Orchard Road", new BigDecimal(estimate));
    }

    @Test
    void submitsClaimAndRecordsIdempotencyKey() {
        when(keys.find(CLAIMANT_ID, "key-12345678")).thenReturn(Optional.empty());
        when(policies.findByPolicyNumber("SG-MTR-0001")).thenReturn(Optional.of(policy(CLAIMANT_ID)));
        when(claims.nextClaimNumber(Market.SG, 2026)).thenReturn(ClaimNumber.of(Market.SG, 2026, 42));
        when(claims.save(any())).thenAnswer(inv -> inv.getArgument(0));

        SubmitClaimUseCase.Result result = useCase.handle(command("4500"));

        assertThat(result.replayed()).isFalse();
        Claim claim = result.claim();
        assertThat(claim.getStatus()).isEqualTo(ClaimStatus.SUBMITTED);
        assertThat(claim.getClaimNumber().value()).isEqualTo("CLM-SG-2026-000042");
        assertThat(claim.getReserve()).isEqualTo(sgd("4500"));
        verify(keys).record(eq(CLAIMANT_ID), eq("key-12345678"), eq(command("4500").fingerprint()),
                eq(claim.getId()), eq(NOW));
    }

    @Test
    void sameKeyAndBodyReturnsOriginalClaimWithoutCreatingAnother() {
        Claim original = ClaimFixtures.submitted();
        when(keys.find(CLAIMANT_ID, "key-12345678")).thenReturn(Optional.of(
                new IdempotencyKeyStore.StoredSubmission(command("4500").fingerprint(), original.getId())));
        when(claims.findById(original.getId())).thenReturn(Optional.of(original));

        SubmitClaimUseCase.Result result = useCase.handle(command("4500.00"));

        assertThat(result.replayed()).isTrue();
        assertThat(result.claim()).isSameAs(original);
        verify(claims, never()).save(any());
        verify(keys, never()).record(any(), anyString(), anyString(), any(), any());
    }

    @Test
    void sameKeyWithDifferentBodyIsRejected() {
        when(keys.find(CLAIMANT_ID, "key-12345678")).thenReturn(Optional.of(
                new IdempotencyKeyStore.StoredSubmission(command("4500").fingerprint(), UUID.randomUUID())));

        assertThatThrownBy(() -> useCase.handle(command("9999")))
                .isInstanceOf(DomainRuleViolationException.class)
                .extracting(e -> ((DomainException) e).code()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
    }

    @Test
    void unknownPolicyAndSomeoneElsesPolicyLookTheSame() {
        when(keys.find(any(), anyString())).thenReturn(Optional.empty());
        when(policies.findByPolicyNumber("SG-MTR-0001"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(policy(OTHER_CLAIMANT_ID)));

        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> useCase.handle(command("100")))
                    .isInstanceOf(DomainRuleViolationException.class)
                    .extracting(e -> ((DomainException) e).code()).isEqualTo("POLICY_NOT_FOUND");
        }
        verify(claims, never()).save(any());
    }

    @Test
    void staffCannotReportClaims() {
        SubmitClaimCommand byHandler = new SubmitClaimCommand(handler(), "key-12345678", "SG-MTR-0001",
                ProductType.MOTOR, LocalDate.parse("2026-11-28"), "desc", "loc", BigDecimal.TEN);
        assertThatThrownBy(() -> useCase.handle(byHandler)).isInstanceOf(ActionForbiddenException.class);
    }

    @Test
    void fingerprintIgnoresTrailingZerosButNotContent() {
        assertThat(command("4500").fingerprint()).isEqualTo(command("4500.00").fingerprint())
                .hasSize(64)
                .isNotEqualTo(command("4501").fingerprint());
    }
}
