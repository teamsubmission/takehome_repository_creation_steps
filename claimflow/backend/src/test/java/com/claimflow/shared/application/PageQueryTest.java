package com.claimflow.shared.application;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PageQueryTest {

    @Test
    void parsesSortDirectionDefaultingToDescending() {
        assertThat(PageQuery.of(0, 20, "status,asc", "reportedAt")).isEqualTo(new PageQuery(0, 20, "status", true));
        assertThat(PageQuery.of(0, 20, "status", "reportedAt").ascending()).isFalse();
        assertThat(PageQuery.of(0, 20, null, "reportedAt").sortField()).isEqualTo("reportedAt");
    }

    @Test
    void capsPageSize() {
        assertThatThrownBy(() -> new PageQuery(0, 101, "x", true)).isInstanceOf(InvalidRequestException.class)
                .extracting(e -> ((InvalidRequestException) e).field()).isEqualTo("size");
        assertThatThrownBy(() -> new PageQuery(-1, 10, "x", true)).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void pageResultMapsContent() {
        PageResult<Integer> page = new PageResult<>(List.of(1, 2), 0, 2, 5, 3);
        assertThat(page.map(i -> i * 10).content()).containsExactly(10, 20);
        assertThat(page.map(String::valueOf).totalElements()).isEqualTo(5);
    }
}
