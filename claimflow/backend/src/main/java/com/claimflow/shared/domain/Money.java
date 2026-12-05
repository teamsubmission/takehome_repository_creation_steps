package com.claimflow.shared.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;
import java.util.Objects;

/**
 * An amount of money in one currency, e.g. SGD 4,500.00.
 *
 * <p>Beginner notes, because money bugs are expensive:
 * <ul>
 *   <li><b>Never use {@code double} for money.</b> {@code 0.1 + 0.2 == 0.30000000000000004} in
 *       floating point. {@link BigDecimal} is exact.</li>
 *   <li><b>Never mix currencies.</b> Adding SGD to HKD is a bug, so {@code plus()} etc. throw if the
 *       currencies differ. Dashboards therefore show one total <i>per currency</i>.</li>
 *   <li><b>Decimal places follow the currency</b>: SGD has 2 (cents), IDR has 0. Rounding uses
 *       HALF_EVEN ("banker's rounding"), which avoids always rounding .5 up and so drifting upwards.</li>
 * </ul>
 * It's a Java {@code record}: immutable, so {@code a.plus(b)} returns a new Money and never changes {@code a}.
 */
public record Money(BigDecimal amount, Currency currency) implements Comparable<Money> {

    public Money {
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(currency, "currency");
        amount = amount.setScale(currency.getDefaultFractionDigits(), RoundingMode.HALF_EVEN);
    }

    public static Money of(BigDecimal amount, Currency currency) {
        return new Money(amount, currency);
    }

    public static Money of(String amount, String currencyCode) {
        return new Money(new BigDecimal(amount), Currency.getInstance(currencyCode));
    }

    public static Money zero(Currency currency) {
        return new Money(BigDecimal.ZERO, currency);
    }

    public Money plus(Money other) {
        requireSameCurrency(other);
        return new Money(amount.add(other.amount), currency);
    }

    public Money minus(Money other) {
        requireSameCurrency(other);
        return new Money(amount.subtract(other.amount), currency);
    }

    public Money min(Money other) {
        requireSameCurrency(other);
        return compareTo(other) <= 0 ? this : other;
    }

    public boolean isGreaterThan(Money other) {
        return compareTo(other) > 0;
    }

    public boolean isPositive() {
        return amount.signum() > 0;
    }

    public boolean isNegative() {
        return amount.signum() < 0;
    }

    public boolean isZero() {
        return amount.signum() == 0;
    }

    @Override
    public int compareTo(Money other) {
        requireSameCurrency(other);
        return amount.compareTo(other.amount);
    }

    private void requireSameCurrency(Money other) {
        Objects.requireNonNull(other, "other");
        if (!currency.equals(other.currency)) {
            throw new DomainRuleViolationException("CURRENCY_MISMATCH",
                    "Cannot combine " + currency.getCurrencyCode() + " with " + other.currency.getCurrencyCode());
        }
    }

    @Override
    public String toString() {
        return currency.getCurrencyCode() + " " + amount.toPlainString();
    }
}
