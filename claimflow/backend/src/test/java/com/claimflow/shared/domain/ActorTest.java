package com.claimflow.shared.domain;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ActorTest {

    @Test
    void marketScopedActorCoversOnlyItsMarket() {
        Actor handler = new Actor(UUID.randomUUID(), Role.HANDLER, Market.MY);
        assertThat(handler.covers(Market.MY)).isTrue();
        assertThat(handler.covers(Market.TH)).isFalse();
        assertThat(handler.isStaff()).isTrue();
        assertThat(handler.marketScope()).contains(Market.MY);
    }

    @Test
    void regionalManagerCoversAllMarkets() {
        Actor regional = new Actor(UUID.randomUUID(), Role.MANAGER, null);
        assertThat(regional.covers(Market.ID)).isTrue();
        assertThat(regional.marketScope()).isEmpty();
    }

    @Test
    void onlyManagersMayBeRegional() {
        assertThatThrownBy(() -> new Actor(UUID.randomUUID(), Role.HANDLER, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new Actor(UUID.randomUUID(), Role.CLAIMANT, Market.SG).isStaff()).isFalse();
    }
}
