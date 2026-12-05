package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool;

import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Planner work started before the primary hop. {@link #join()} is the happens-before edge
 * that publishes rendered messages to the caller. A hop that is not joined does not become
 * the response.
 */
public final class PlannerHop {

    private enum State {
        PENDING,
        JOINED,
        CANCELLED
    }

    private final AtomicReference<State> state = new AtomicReference<>(State.PENDING);
    private final AtomicLong joinWaitNanos = new AtomicLong();
    private volatile FutureTask<?> task;

    public void bind(FutureTask<?> task) {
        this.task = task;
        if (state.get() == State.CANCELLED) {
            task.cancel(true);
        }
    }

    public void join() {
        if (!state.compareAndSet(State.PENDING, State.JOINED)) {
            throw new CancellationException("planner hop was cancelled");
        }
        FutureTask<?> current = task;
        if (current == null) {
            throw new IllegalStateException("planner hop has no task");
        }
        long started = System.nanoTime();
        try {
            current.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            current.cancel(true);
            throw new CancellationException("planner hop interrupted");
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException("planner hop failed", cause);
        } finally {
            joinWaitNanos.addAndGet(System.nanoTime() - started);
        }
    }

    public void cancel() {
        if (!state.compareAndSet(State.PENDING, State.CANCELLED)) {
            return;
        }
        FutureTask<?> current = task;
        if (current != null) {
            current.cancel(true);
        }
    }

    public boolean joined() {
        return state.get() == State.JOINED;
    }

    public boolean isCancelled() {
        return state.get() == State.CANCELLED;
    }

    public long joinWaitNanos() {
        return joinWaitNanos.get();
    }
}
