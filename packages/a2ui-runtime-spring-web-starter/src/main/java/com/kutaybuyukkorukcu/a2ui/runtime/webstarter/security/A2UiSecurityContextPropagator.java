package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.security;

import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiRequestContextPropagator;
import java.util.concurrent.Callable;
import org.springframework.security.concurrent.DelegatingSecurityContextCallable;
import org.springframework.security.concurrent.DelegatingSecurityContextRunnable;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import reactor.core.CoreSubscriber;
import reactor.core.publisher.Flux;

/**
 * Copies {@link SecurityContextHolder} from the stream request and restores that
 * copy around each background task. After the task, the worker's previous
 * context is restored so a pooled thread cannot keep the signed-in user.
 */
public final class A2UiSecurityContextPropagator implements A2UiRequestContextPropagator {

    @Override
    public Object capture() {
        return copyCurrent();
    }

    @Override
    public Runnable decorate(Object captured, Runnable task) {
        return new DelegatingSecurityContextRunnable(task, asContext(captured));
    }

    @Override
    public <T> Callable<T> decorate(Object captured, Callable<T> task) {
        return new DelegatingSecurityContextCallable<>(task, asContext(captured));
    }

    @Override
    public <T> Flux<T> propagate(Flux<T> stream) {
        SecurityContext captured = copyCurrent();
        return new Flux<T>() {
            @Override
            public void subscribe(CoreSubscriber<? super T> actual) {
                SecurityContext previous = SecurityContextHolder.getContext();
                try {
                    SecurityContextHolder.setContext(captured);
                    stream.subscribe(actual);
                } finally {
                    SecurityContextHolder.setContext(previous);
                }
            }
        };
    }

    static SecurityContext copyCurrent() {
        SecurityContext copy = SecurityContextHolder.createEmptyContext();
        SecurityContext current = SecurityContextHolder.getContext();
        if (current != null) {
            copy.setAuthentication(current.getAuthentication());
        }
        return copy;
    }

    private static SecurityContext asContext(Object captured) {
        if (captured instanceof SecurityContext context) {
            return context;
        }
        return SecurityContextHolder.createEmptyContext();
    }
}
