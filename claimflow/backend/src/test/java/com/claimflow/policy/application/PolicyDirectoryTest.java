package com.claimflow.policy.application;

import com.claimflow.policy.domain.Policy;
import com.claimflow.policy.domain.PolicyStatus;
import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.Money;
import com.claimflow.shared.domain.ProductType;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PolicyDirectoryTest {

    @Test
    void delegatesToRepositoryAndReportsActivity() {
        UUID holder = UUID.randomUUID();
        Policy lapsed = new Policy(UUID.randomUUID(), "AU-PRP-0901", holder, "Olivia", ProductType.PROPERTY,
                Market.AU, Money.of("700000", "AUD"), Money.of("1500", "AUD"), LocalDate.MIN, LocalDate.MAX,
                PolicyStatus.LAPSED);
        PolicyRepository repository = mock(PolicyRepository.class);
        when(repository.findByPolicyNumber("AU-PRP-0901")).thenReturn(Optional.of(lapsed));
        when(repository.findByHolder(holder)).thenReturn(List.of(lapsed));
        when(repository.findAllActive()).thenReturn(List.of());
        PolicyDirectory directory = new PolicyDirectory(repository);

        assertThat(directory.findByPolicyNumber("AU-PRP-0901")).contains(lapsed);
        assertThat(directory.policiesHeldBy(holder)).containsExactly(lapsed);
        assertThat(directory.activePolicies()).isEmpty();
        assertThat(lapsed.isActive()).isFalse();
    }
}
