package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Resolves the caller scope for {@code POST /a2ui/actions} replay keys.
 * Hosts override the auto-configured bean to use a JWT claim, a tenant id, or
 * another identity the servlet principal does not carry.
 */
@FunctionalInterface
public interface A2UiCallerScopeResolver {

    A2UiCallerScope resolve(HttpServletRequest request);
}
