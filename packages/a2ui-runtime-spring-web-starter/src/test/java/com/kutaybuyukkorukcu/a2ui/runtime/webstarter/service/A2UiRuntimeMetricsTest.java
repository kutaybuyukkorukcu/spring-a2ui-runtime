package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class A2UiRuntimeMetricsTest {

    private SimpleMeterRegistry registry;
    private A2UiRuntimeMetrics metrics;

    @BeforeEach
    void setUp() {
        registry = new SimpleMeterRegistry();
        metrics = new A2UiRuntimeMetrics(() -> registry);
    }

    @Test
    void shouldRecordDynamicValidationAndSurfaceCounters() {
        metrics.recordDynamicValidationFailed();
        metrics.recordDynamicValidationRetrySuccess();
        metrics.recordDynamicValidationRetryFailed();
        metrics.recordDynamicSurfaceGenerated();

        assertThat(registry.counter("a2ui.dynamic.validation.failed").count()).isEqualTo(1.0);
        assertThat(registry.counter("a2ui.dynamic.validation.retry.success").count()).isEqualTo(1.0);
        assertThat(registry.counter("a2ui.dynamic.validation.retry.failed").count()).isEqualTo(1.0);
        assertThat(registry.counter("a2ui.dynamic.surface.generated").count()).isEqualTo(1.0);
    }

    @Test
    void noopShouldNotThrowWhenRecordingDynamicCounters() {
        A2UiRuntimeMetrics noop = A2UiRuntimeMetrics.noop();

        noop.recordDynamicValidationFailed();
        noop.recordDynamicValidationRetrySuccess();
        noop.recordDynamicValidationRetryFailed();
        noop.recordDynamicSurfaceGenerated();
    }

    @Test
    void shouldTagRejectedCountersWithReason() {
        metrics.recordActionRejected("confirmation");
        metrics.recordPolicyRejected("component");

        assertThat(registry.counter(
                "a2ui.action.rejected",
                "kind", "event",
                "outcome", "rejected",
                "name", "unknown",
                "reason", "confirmation").count()).isEqualTo(1.0);
        assertThat(registry.counter(
                "a2ui.policy.rejected",
                "kind", "event",
                "outcome", "rejected",
                "name", "unknown",
                "reason", "confirmation").count()).isEqualTo(1.0);
        assertThat(registry.counter(
                "a2ui.policy.rejected",
                "kind", "event",
                "outcome", "rejected",
                "name", "unknown",
                "reason", "component").count()).isEqualTo(1.0);
    }

    @Test
    void shouldRecordGenerationContextChars() {
        metrics.recordGenerationContextChars(42);

        assertThat(registry.find("a2ui.generation.context.chars").summary().count()).isEqualTo(1L);
        assertThat(registry.find("a2ui.generation.context.chars").summary().totalAmount()).isEqualTo(42.0);
    }

    @Test
    void shouldRecordComposeHopTimerWithHopTag() {
        metrics.recordComposeHop(A2UiComposeHop.PRIMARY, Duration.ofMillis(4));
        metrics.recordComposeHop(A2UiComposeHop.PLANNER, Duration.ofMillis(9));
        metrics.recordComposeHop(A2UiComposeHop.PLANNER, Duration.ofMillis(2));

        assertThat(registry.find("a2ui.dynamic.hop").tag("hop", "primary").timer().count()).isEqualTo(1);
        assertThat(registry.find("a2ui.dynamic.hop").tag("hop", "planner").timer().count()).isEqualTo(2);
        assertThat(registry.find("a2ui.dynamic.hop").timers()).hasSize(2);
    }

    @Test
    void meterFailureDoesNotReplaceTheComposeException() {
        AtomicInteger reads = new AtomicInteger();
        SimpleMeterRegistry live = new SimpleMeterRegistry();
        A2UiRuntimeMetrics failing = new A2UiRuntimeMetrics(() -> {
            if (reads.getAndIncrement() == 0) {
                return live;
            }
            throw new IllegalStateException("registry-down");
        });
        IllegalStateException composeFailure = new IllegalStateException("planner-call-failed");

        assertThatThrownBy(() -> {
            try {
                throw composeFailure;
            } finally {
                failing.recordComposeHop(A2UiComposeHop.PLANNER, Duration.ofMillis(1));
            }
        }).isSameAs(composeFailure);
    }

    @Test
    void noopShouldNotThrowWhenRecordingComposeHop() {
        A2UiRuntimeMetrics noop = A2UiRuntimeMetrics.noop();

        noop.recordComposeHop(A2UiComposeHop.PRIMARY, Duration.ofMillis(1));
        noop.recordComposeHop(null, Duration.ofMillis(1));
        noop.recordComposeHop(A2UiComposeHop.PLANNER, Duration.ofNanos(-1));
    }

    @Test
    void noopShouldNotThrowWhenRecordingGenerationContextChars() {
        A2UiRuntimeMetrics noop = A2UiRuntimeMetrics.noop();

        noop.recordGenerationContextChars(100);
        noop.recordGenerationContextChars(-1);
    }
}
