package com.kutaybuyukkorukcu.a2ui.runtime.agent.support;

import java.util.concurrent.atomic.AtomicReference;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Host tool with no identity argument. Records the Authentication visible on the
 * calling thread so a stream test can assert SecurityContext propagation.
 */
public class CurrentUserTools {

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

    @Tool(name = "currentUser", description = "Return the signed-in user for this request")
    public String currentUser() {
        invoked.set(true);
        threadName.set(Thread.currentThread().getName());
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        seen.set(authentication);
        return authentication == null ? "none" : authentication.getName();
    }
}
