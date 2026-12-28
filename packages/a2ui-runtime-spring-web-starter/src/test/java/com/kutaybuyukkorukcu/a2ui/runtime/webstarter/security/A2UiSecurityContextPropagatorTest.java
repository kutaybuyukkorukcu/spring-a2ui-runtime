package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Integration tests reinstall the current request's copy on every hop, so they
 * stay green if a worker keeps the previous user. This test reuses one worker
 * and asserts the restore itself.
 */
class A2UiSecurityContextPropagatorTest {

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void decorateRestoresTheWorkerSoALaterTaskCannotSeeThePreviousUser() throws Exception {
        A2UiSecurityContextPropagator propagator = new A2UiSecurityContextPropagator();
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            SecurityContextHolder.getContext()
                    .setAuthentication(
                            UsernamePasswordAuthenticationToken.authenticated("alice", "n/a", List.of()));
            Object captured = propagator.capture();
            SecurityContextHolder.clearContext();

            AtomicReference<String> during = new AtomicReference<>();
            worker.submit(propagator.decorate(captured, () -> {
                        Authentication authentication =
                                SecurityContextHolder.getContext().getAuthentication();
                        during.set(authentication == null ? null : authentication.getName());
                    }))
                    .get(5, TimeUnit.SECONDS);
            assertThat(during.get()).isEqualTo("alice");

            AtomicReference<Authentication> after = new AtomicReference<>();
            worker.submit(() -> after.set(SecurityContextHolder.getContext().getAuthentication()))
                    .get(5, TimeUnit.SECONDS);
            assertThat(after.get())
                    .as("a later task on the same worker must not keep the previous principal")
                    .isNull();
        } finally {
            worker.shutdownNow();
        }
    }
}
