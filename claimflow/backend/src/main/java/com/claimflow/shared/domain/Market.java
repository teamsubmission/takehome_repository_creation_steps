package com.claimflow.shared.domain;

import java.time.ZoneId;
import java.util.Currency;

/** The six APAC markets, each with its settlement currency and local time zone (used for "today"). */
public enum Market {
    SG("SGD", "Asia/Singapore"),
    HK("HKD", "Asia/Hong_Kong"),
    AU("AUD", "Australia/Sydney"),
    MY("MYR", "Asia/Kuala_Lumpur"),
    TH("THB", "Asia/Bangkok"),
    ID("IDR", "Asia/Jakarta");

    private final Currency currency;
    private final ZoneId zone;

    Market(String currencyCode, String zoneId) {
        this.currency = Currency.getInstance(currencyCode);
        this.zone = ZoneId.of(zoneId);
    }

    public Currency currency() {
        return currency;
    }

    public ZoneId zone() {
        return zone;
    }
}
