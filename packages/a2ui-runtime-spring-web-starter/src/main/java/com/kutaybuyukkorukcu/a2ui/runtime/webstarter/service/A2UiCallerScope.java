package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

/**
 * Identity bucket for process-local ingress replay. An event key or a function
 * key cannot be built without one of these values.
 *
 * <p>{@link Anonymous} is a distinct case from {@link Named}. A principal whose
 * name is {@code anonymous} does not share the unauthenticated bucket. Hosts
 * that need a tenant or customer id supply {@link A2UiCallerScopeResolver}.
 */
public sealed interface A2UiCallerScope {

    /**
     * Shared scope for requests that have no caller identity. Anonymous callers
     * still dedupe among themselves.
     */
    A2UiCallerScope ANONYMOUS = new Anonymous();

    static A2UiCallerScope named(String name) {
        return new Named(name);
    }

    record Anonymous() implements A2UiCallerScope {}

    record Named(String name) implements A2UiCallerScope {
        public Named {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("caller scope required");
            }
        }
    }
}
