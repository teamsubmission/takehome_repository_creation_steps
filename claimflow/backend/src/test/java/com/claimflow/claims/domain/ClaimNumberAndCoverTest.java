package com.claimflow.claims.domain;

import com.claimflow.shared.domain.Market;
import com.claimflow.shared.domain.ProductType;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static com.claimflow.claims.domain.ClaimFixtures.cover;
import static com.claimflow.claims.domain.ClaimFixtures.sgd;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClaimNumberAndCoverTest {

    @Test
    void claimNumberIsZeroPaddedPerMarketAndYear() {
        assertThat(ClaimNumber.of(Market.ID, 2026, 7).value()).isEqualTo("CLM-ID-2026-000007");
    }

    @Test
    void claimNumberRejectsMalformedValuesAndOverflow() {
        assertThatThrownBy(() -> new ClaimNumber("CLM-XX-2026-000001")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ClaimNumber.of(Market.SG, 2026, 1_000_000)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ClaimNumber.of(Market.SG, 2026, 0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void maximumPayableIsSumInsuredLessExcessButNeverNegative() {
        assertThat(cover().maximumPayable()).isEqualTo(sgd("79400"));
        Cover tiny = new Cover(cover().policyId(), "SG-MTR-0002", cover().holderId(), "x", ProductType.MOTOR,
                Market.SG, sgd("500"), sgd("600"), LocalDate.MIN, LocalDate.MAX, true);
        assertThat(tiny.maximumPayable()).isEqualTo(sgd("0"));
        assertThat(tiny.currency().getCurrencyCode()).isEqualTo("SGD");
    }
}
