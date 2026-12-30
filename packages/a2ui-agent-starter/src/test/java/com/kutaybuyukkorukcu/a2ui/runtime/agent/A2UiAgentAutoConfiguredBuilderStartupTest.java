package com.kutaybuyukkorukcu.a2ui.runtime.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime.A2UiAgentFactsSurfaceRuntime;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.FactsThenComposeChatModel;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.LookupStockTools;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiSurfaceRuntime;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Hosts that rely on Spring AI's auto-configured {@code ChatClient.Builder}
 * must still activate the facts hop and fail unknown allow-list names.
 */
class A2UiAgentAutoConfiguredBuilderStartupTest {

    @Test
    void unknownAllowListNameFailsStartupWithAutoConfiguredChatClientBuilder() {
        assertThatThrownBy(() -> {
                    try (ConfigurableApplicationContext ignored = new SpringApplicationBuilder(AutoBuilderApp.class)
                            .web(WebApplicationType.SERVLET)
                            .properties(
                                    "a2ui.agent.tools=notARealTool",
                                    "server.port=0")
                            .run()) {
                        // Context must not start.
                    }
                })
                .hasStackTraceContaining("notARealTool")
                .hasStackTraceContaining("lookupStock");
    }

    @Test
    void knownAllowListNameWrapsComposeWithAutoConfiguredChatClientBuilder() {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(AutoBuilderApp.class)
                .web(WebApplicationType.SERVLET)
                .properties(
                        "a2ui.agent.tools=lookupStock",
                        "server.port=0")
                .run()) {
            assertThat(context.getBean(A2UiSurfaceRuntime.class))
                    .isInstanceOf(A2UiAgentFactsSurfaceRuntime.class);
        }
    }

    @Configuration
    @EnableAutoConfiguration
    static class AutoBuilderApp {

        @Bean
        FactsThenComposeChatModel chatModel() {
            return new FactsThenComposeChatModel();
        }

        @Bean
        LookupStockTools lookupStockTools() {
            return new LookupStockTools();
        }
    }
}
