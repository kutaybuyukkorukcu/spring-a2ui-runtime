package com.kutaybuyukkorukcu.a2ui.runtime.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.FactsThenComposeChatModel;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.LookupStockTools;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

class A2UiAgentUnknownToolStartupTest {

    @Test
    void unknownAllowListNameFailsStartupAndListsAvailableTools() {
        assertThatThrownBy(() -> {
                    try (ConfigurableApplicationContext ignored = new SpringApplicationBuilder(UnknownToolApp.class)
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
    void knownAllowListNameStarts() {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(UnknownToolApp.class)
                .web(WebApplicationType.SERVLET)
                .properties(
                        "a2ui.agent.tools=lookupStock",
                        "server.port=0")
                .run()) {
            assertThat(context.isActive()).isTrue();
        }
    }

    @Configuration
    @EnableAutoConfiguration
    static class UnknownToolApp {

        @Bean
        FactsThenComposeChatModel chatModel() {
            return new FactsThenComposeChatModel();
        }

        @Bean
        ChatClient.Builder chatClientBuilder(ChatModel chatModel) {
            return ChatClient.builder(chatModel);
        }

        @Bean
        LookupStockTools lookupStockTools() {
            return new LookupStockTools();
        }
    }
}
