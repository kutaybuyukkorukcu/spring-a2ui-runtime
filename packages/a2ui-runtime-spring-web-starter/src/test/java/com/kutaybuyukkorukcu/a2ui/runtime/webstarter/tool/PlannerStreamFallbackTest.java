package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PlannerStreamFallbackTest {

    @Test
    void allowsOnlyAnUpFrontStreamingRefusal() {
        UnsupportedOperationException refusal =
                new UnsupportedOperationException("streaming is not supported");

        assertThat(PlannerStreamFallback.allowed(refusal, false, false)).isTrue();
        assertThat(PlannerStreamFallback.allowed(refusal, true, false)).isFalse();
        assertThat(PlannerStreamFallback.allowed(refusal, false, true)).isFalse();
        assertThat(PlannerStreamFallback.allowed(
                new UnsupportedOperationException("provider failed mid stream"), false, false)).isFalse();
        assertThat(PlannerStreamFallback.allowed(
                new IllegalStateException("wrapped", refusal), false, false)).isTrue();
    }
}
