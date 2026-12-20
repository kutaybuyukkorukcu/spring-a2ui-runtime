package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

/**
 * Identity bucket for process-local ingress replay. An event key or a function
 * key cannot be built without one of these values.
 *
 * <p>Requests with no authenticated principal share {@link #ANONYMOUS}. Hosts
 * that need a tenant or customer id supply {@link A2UiCallerScopeResolver}.
 */
public record A2UiCallerScope(String value) {

    /**
     * Shared scope for requests that have no caller identity. Anonymous callers
     * still dedupe among themselves.
     */
    public static final A2UiCallerScope ANONYMOUS = new A2UiCallerScope("anonymous");

    public A2UiCallerScope {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("caller scope required");
        }
    }
}
