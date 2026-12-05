package com.claimflow.workload.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Outstanding liability per currency. Amounts in different currencies are never summed together. */
public record ExposureView(String scope, Instant asOf, List<CurrencyExposure> currencies) {

    public record CurrencyExposure(String currency, BigDecimal outstanding, int openClaims, List<Line> breakdown) {
    }

    public record Line(String market, String type, BigDecimal outstanding, int openClaims) {
    }
}
