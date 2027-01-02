package com.kutaybuyukkorukcu.a2ui.runtime.agent;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.FactsThenComposeChatModel;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.LookupStockTools;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Scope;

/**
 * A second {@code ChatModel} still counts when it is not a singleton. Startup
 * must fail until the host names the facts-hop model.
 */
class A2UiAgentPrototypeChatModelStartupTest {

    @Test
    void prototypeChatModelWithoutExplicitChoiceFailsStartupAndListsCandidates() {
        assertThatThrownBy(() -> {
                    try (ConfigurableApplicationContext ignored = new SpringApplicationBuilder(PrototypeApp.class)
                            .web(WebApplicationType.SERVLET)
                            .properties(
                                    "a2ui.agent.tools=lookupStock",
                                    "server.port=0")
                            .run()) {
                        // Context must not start.
                    }
                })
                .hasStackTraceContaining("scriptedChatModel")
                .hasStackTraceContaining("secondChatModel")
                .hasStackTraceContaining("a2ui.agent.chat-model");
    }

    @Configuration
    @EnableAutoConfiguration
    static class PrototypeApp {

        @Bean
        FactsThenComposeChatModel scriptedChatModel() {
            return new FactsThenComposeChatModel();
        }

        @Bean
        @Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
        ChatModel secondChatModel() {
            return new FactsThenComposeChatModel();
        }

        @Bean
        ChatClient.Builder chatClientBuilder(@Qualifier("scriptedChatModel") ChatModel chatModel) {
            return ChatClient.builder(chatModel);
        }

        @Bean
        LookupStockTools lookupStockTools() {
            return new LookupStockTools();
        }
    }
}
