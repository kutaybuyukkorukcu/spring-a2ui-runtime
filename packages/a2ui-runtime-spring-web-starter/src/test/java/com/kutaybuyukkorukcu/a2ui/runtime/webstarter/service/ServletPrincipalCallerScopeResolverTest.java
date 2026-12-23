package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ServletPrincipalCallerScopeResolverTest {

    private final ServletPrincipalCallerScopeResolver resolver = new ServletPrincipalCallerScopeResolver();

    @Test
    void principalNameBecomesTheCallerScope() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setUserPrincipal(() -> "alice");

        assertThat(resolver.resolve(request)).isEqualTo(A2UiCallerScope.named("alice"));
    }

    @Test
    void missingOrBlankPrincipalUsesTheAnonymousScope() {
        MockHttpServletRequest missing = new MockHttpServletRequest();
        MockHttpServletRequest blank = new MockHttpServletRequest();
        blank.setUserPrincipal(() -> "  ");

        assertThat(resolver.resolve(null)).isEqualTo(A2UiCallerScope.ANONYMOUS);
        assertThat(resolver.resolve(missing)).isEqualTo(A2UiCallerScope.ANONYMOUS);
        assertThat(resolver.resolve(blank)).isEqualTo(A2UiCallerScope.ANONYMOUS);
    }

    @Test
    void principalNamedAnonymousIsANamedScope() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setUserPrincipal(() -> "anonymous");

        assertThat(resolver.resolve(request)).isEqualTo(A2UiCallerScope.named("anonymous"));
        assertThat(resolver.resolve(request)).isNotEqualTo(A2UiCallerScope.ANONYMOUS);
    }

    @Test
    void blankCallerScopeIsRejected() {
        assertThatThrownBy(() -> A2UiCallerScope.named(" "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("caller scope required");
        assertThatThrownBy(() -> A2UiCallerScope.named(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("caller scope required");
    }
}
