package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class A2UiTemplateCallsTest {

    @Test
    void findsCallsInInterpolationsArgumentsAndNestedBlocks() {
        assertThat(A2UiTemplateCalls.in("Hello, ${/user/firstName}! ${now()}")).containsExactly("now");
        assertThat(A2UiTemplateCalls.in("${formatDate(value:${/currentDate}, format:'yyyy-MM-dd')}"))
                .containsExactly("formatDate");
        assertThat(A2UiTemplateCalls.in("${upper(value:${now()})}")).containsExactly("upper", "now");
        assertThat(A2UiTemplateCalls.in("#${@index(offset: 1)}")).containsExactly("@index");
    }

    @Test
    void escapedDelimitersQuotedTextAndLiteralsAreNotCalls() {
        assertThat(A2UiTemplateCalls.in("\\${now()} ${x} ${'${now()}'} ${-1.5e3} ${true}")).isEmpty();
        assertThat(A2UiTemplateCalls.in("plain text")).isEmpty();
    }

    @Test
    void malformedTemplateKeepsTheCallsFoundBeforeTheError() {
        assertThat(A2UiTemplateCalls.in("${now()} ${broken(1)} ${after()}")).containsExactly("now", "broken");
        assertThat(A2UiTemplateCalls.in("${now()} ${unclosed(")).containsExactly("now");
    }
}
