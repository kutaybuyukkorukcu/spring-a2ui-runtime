package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import jakarta.servlet.http.HttpServletRequest;
import java.security.Principal;

/**
 * Default caller scope: {@link HttpServletRequest#getUserPrincipal()} name.
 * Works with Spring Security and with container authentication. A missing or
 * blank principal becomes {@link A2UiCallerScope#ANONYMOUS}.
 */
public final class ServletPrincipalCallerScopeResolver implements A2UiCallerScopeResolver {

    @Override
    public A2UiCallerScope resolve(HttpServletRequest request) {
        if (request == null) {
            return A2UiCallerScope.ANONYMOUS;
        }
        Principal principal = request.getUserPrincipal();
        if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
            return A2UiCallerScope.ANONYMOUS;
        }
        return A2UiCallerScope.named(principal.getName());
    }
}
