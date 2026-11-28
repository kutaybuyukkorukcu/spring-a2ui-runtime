package com.kutaybuyukkorukcu.a2ui.runtime.catalog;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class A2UiIdentifiersTest {

    @Test
    void shouldAcceptUax31IdentifiersTheRendererAccepts() {
        assertThat(A2UiIdentifiers.isUax31("user_card")).isTrue();
        assertThat(A2UiIdentifiers.isUax31("root")).isTrue();
        assertThat(A2UiIdentifiers.isUax31("_id")).isTrue();
        assertThat(A2UiIdentifiers.isUax31("café")).isTrue();
    }

    @Test
    void shouldRejectIdentifiersTheRendererRejects() {
        assertThat(A2UiIdentifiers.isUax31("user-card")).isFalse();
        assertThat(A2UiIdentifiers.isUax31("$id")).isFalse();
        assertThat(A2UiIdentifiers.isUax31("1btn")).isFalse();
        assertThat(A2UiIdentifiers.isUax31("")).isFalse();
        assertThat(A2UiIdentifiers.isUax31(null)).isFalse();
    }
}
