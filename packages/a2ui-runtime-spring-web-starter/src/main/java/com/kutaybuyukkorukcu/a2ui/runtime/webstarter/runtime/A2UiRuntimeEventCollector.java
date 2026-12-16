package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Collects utilization events for one request. Thread-safe for that request.
 * {@link #sendLive(Consumer)} hands each event to the SSE flux and does not also buffer it.
 * {@link #DISABLED} ignores hooks so a shared singleton cannot carry one request's cancel.
 */
public final class A2UiRuntimeEventCollector {

    public static final A2UiRuntimeEventCollector DISABLED = new A2UiRuntimeEventCollector(null, false);

    private final String runId;
    private final boolean enabled;
    private final List<A2UiRuntimeEvent> events = Collections.synchronizedList(new ArrayList<>());
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private volatile Consumer<A2UiRuntimeEvent> live;
    private volatile Runnable onCancel;

    public A2UiRuntimeEventCollector(String runId, boolean enabled) {
        this.runId = runId;
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Delivers later events to {@code consumer} instead of the buffer. One request, one consumer.
     */
    public void sendLive(Consumer<A2UiRuntimeEvent> consumer) {
        if (this == DISABLED || consumer == null) {
            return;
        }
        this.live = consumer;
    }

    /**
     * Runs {@code action} when the subscriber cancels. An action registered after
     * {@link #cancel()} still runs, so a disconnect during setup is not lost.
     */
    public void onCancel(Runnable action) {
        if (this == DISABLED || action == null) {
            return;
        }
        this.onCancel = action;
        if (cancelled.get()) {
            action.run();
        }
    }

    public void cancel() {
        if (this == DISABLED) {
            return;
        }
        cancelled.set(true);
        Runnable action = this.onCancel;
        if (action != null) {
            action.run();
        }
    }

    public void toolStart(String toolName) {
        if (!enabled) {
            return;
        }
        publish(new A2UiRuntimeEvent.ToolProgress(runId, toolName, A2UiRuntimeEvent.ToolProgress.PHASE_START));
    }

    public void toolEnd(String toolName) {
        if (!enabled) {
            return;
        }
        publish(new A2UiRuntimeEvent.ToolProgress(runId, toolName, A2UiRuntimeEvent.ToolProgress.PHASE_END));
    }

    public void assistantText(String delta) {
        if (!enabled || delta == null || delta.isBlank()) {
            return;
        }
        publish(new A2UiRuntimeEvent.AssistantText(runId, delta, true));
    }

    /**
     * Progressive surface envelopes during planner streaming. Writes even when lifecycle events are off,
     * as long as a live consumer is bound.
     */
    public void surfaceEnvelope(com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage message) {
        if (this == DISABLED || message == null) {
            return;
        }
        publishSurface(new A2UiRuntimeEvent.Surface(message));
    }

    private void publishSurface(A2UiRuntimeEvent event) {
        Consumer<A2UiRuntimeEvent> consumer = this.live;
        if (consumer != null) {
            consumer.accept(event);
            return;
        }
        events.add(event);
    }

    private void publish(A2UiRuntimeEvent event) {
        Consumer<A2UiRuntimeEvent> consumer = this.live;
        if (consumer != null) {
            consumer.accept(event);
            return;
        }
        events.add(event);
    }

    public List<A2UiRuntimeEvent> drain() {
        if (!enabled || events.isEmpty()) {
            return List.of();
        }
        synchronized (events) {
            if (events.isEmpty()) {
                return List.of();
            }
            List<A2UiRuntimeEvent> copy = List.copyOf(events);
            events.clear();
            return copy;
        }
    }
}
