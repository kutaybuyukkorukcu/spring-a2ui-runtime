package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.integration.support;

import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.prompt.A2UiGenerationContext;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.prompt.A2UiGenerationContextContributor;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.prompt.A2UiGenerationRequest;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Host prompt contributor. Dynamic compose builds the planner system prompt on
 * {@code A2UiComposeExecutor}, so this records the Authentication that host code
 * sees on the planner pool.
 */
public class RecordingPlannerContributor implements A2UiGenerationContextContributor {

    private final AtomicReference<Authentication> seen = new AtomicReference<>();
    private final AtomicReference<String> threadName = new AtomicReference<>();
    private final AtomicReference<Boolean> invoked = new AtomicReference<>(false);

    public void reset() {
        seen.set(null);
        threadName.set(null);
        invoked.set(false);
    }

    public boolean invoked() {
        return Boolean.TRUE.equals(invoked.get());
    }

    public Authentication seen() {
        return seen.get();
    }

    public String threadName() {
        return threadName.get();
    }

    @Override
    public void contribute(A2UiGenerationRequest request, A2UiGenerationContext.Builder context) {
        invoked.set(true);
        threadName.set(Thread.currentThread().getName());
        seen.set(SecurityContextHolder.getContext().getAuthentication());
        context.appendStatic("identity-probe");
    }
}
