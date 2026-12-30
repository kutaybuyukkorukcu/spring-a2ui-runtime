package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime;

import java.util.concurrent.Callable;
import reactor.core.publisher.Flux;

/**
 * Captures request-thread state and restores it around stream work that hops
 * threads. The default is a no-op so apps without Spring Security stay unchanged.
 */
public interface A2UiRequestContextPropagator {

    /**
     * Snapshot of the calling thread's request context. Safe to install later
     * on a worker.
     */
    Object capture();

    /**
     * Install {@code captured} for the duration of {@code task}, then restore
     * the worker's previous context.
     */
    Runnable decorate(Object captured, Runnable task);

    <T> Callable<T> decorate(Object captured, Callable<T> task);

    default Runnable decorate(Runnable task) {
        return decorate(capture(), task);
    }

    default <T> Callable<T> decorate(Callable<T> task) {
        return decorate(capture(), task);
    }

    /**
     * Capture on the calling thread (the stream request) and restore around
     * subscription, which may run later on another thread.
     */
    <T> Flux<T> propagate(Flux<T> stream);

    static A2UiRequestContextPropagator noop() {
        return Noop.INSTANCE;
    }

    enum Noop implements A2UiRequestContextPropagator {
        INSTANCE;

        @Override
        public Object capture() {
            return null;
        }

        @Override
        public Runnable decorate(Object captured, Runnable task) {
            return task;
        }

        @Override
        public <T> Callable<T> decorate(Object captured, Callable<T> task) {
            return task;
        }

        @Override
        public <T> Flux<T> propagate(Flux<T> stream) {
            return stream;
        }
    }
}
