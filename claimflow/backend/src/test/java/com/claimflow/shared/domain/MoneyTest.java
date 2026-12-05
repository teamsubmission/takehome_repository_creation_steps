package com.claimflow.shared.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Currency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MoneyTest {

    @Test
    void normalisesScaleToCurrencyMinorUnitsWithBankersRounding() {
        assertThat(Money.of("10.005", "SGD").amount()).isEqualByComparingTo("10.00");
        assertThat(Money.of("10.015", "SGD").amount()).isEqualByComparingTo("10.02");
        assertThat(Money.of("1500.4", "JPY").amount()).isEqualByComparingTo("1500");
        assertThat(Money.of("1", "SGD")).isEqualTo(Money.of("1.00", "SGD"));
    }

    @Test
    void arithmeticAndComparisonInOneCurrency() {
        Money a = Money.of("100.50", "HKD");
        Money b = Money.of("0.50", "HKD");
        assertThat(a.plus(b)).isEqualTo(Money.of("101", "HKD"));
        assertThat(a.minus(b)).isEqualTo(Money.of("100", "HKD"));
        assertThat(a.min(b)).isEqualTo(b);
        assertThat(b.min(a)).isEqualTo(b);
        assertThat(a.isGreaterThan(b)).isTrue();
        assertThat(b.minus(a).isNegative()).isTrue();
        assertThat(Money.zero(Currency.getInstance("HKD")).isZero()).isTrue();
        assertThat(a.isPositive()).isTrue();
        assertThat(a).hasToString("HKD 100.50");
    }

    @Test
    void neverMixesCurrencies() {
        Money sgd = Money.of("1", "SGD");
        Money aud = Money.of("1", "AUD");
        assertThatThrownBy(() -> sgd.plus(aud))
                .isInstanceOf(DomainRuleViolationException.class)
                .extracting(e -> ((DomainException) e).code()).isEqualTo("CURRENCY_MISMATCH");
        assertThatThrownBy(() -> sgd.compareTo(aud)).isInstanceOf(DomainRuleViolationException.class);
    }

    @Test
    void requiresAmountAndCurrency() {
        assertThatThrownBy(() -> new Money(null, Currency.getInstance("SGD"))).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new Money(BigDecimal.ONE, null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void marketsCarryTheirCurrencyAndZone() {
        assertThat(Market.ID.currency().getCurrencyCode()).isEqualTo("IDR");
        assertThat(Market.AU.zone().getId()).isEqualTo("Australia/Sydney");
    }
}
