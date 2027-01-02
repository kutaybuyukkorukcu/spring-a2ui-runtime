package com.kutaybuyukkorukcu.a2ui.runtime.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime.A2UiAgentFactsSurfaceRuntime;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.FactsThenComposeChatModel;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.LookupStockTools;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiSurfaceRuntime;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.model.tool.DefaultToolCallingManager;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * A host that turns off ChatClient auto-configuration, registers its own
 * builder, and has two {@code ToolCallingManager} beans must still start.
 * The facts hop builds its own manager and does not pick one of those beans.
 */
class A2UiAgentTwoToolCallingManagersStartupTest {

    @Test
    void twoToolCallingManagersWithHostBuilderStartsWhenChatClientAutoConfigIsOff() {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(TwoManagersApp.class)
                .web(WebApplicationType.SERVLET)
                .properties(
                        "a2ui.agent.tools=lookupStock",
                        "spring.ai.chat.client.enabled=false",
                        "server.port=0")
                .run()) {
            assertThat(context.isActive()).isTrue();
            assertThat(context.getBean(A2UiSurfaceRuntime.class))
                    .isInstanceOf(A2UiAgentFactsSurfaceRuntime.class);
            assertThat(context.getBeansOfType(ToolCallingManager.class)).hasSize(2);
        }
    }

    @Configuration
    @EnableAutoConfiguration
    static class TwoManagersApp {

        @Bean
        FactsThenComposeChatModel chatModel() {
            return new FactsThenComposeChatModel();
        }

        @Bean
        ChatClient.Builder chatClientBuilder(ChatModel chatModel) {
            return ChatClient.builder(chatModel);
        }

        @Bean
        ToolCallingManager firstToolCallingManager() {
            return DefaultToolCallingManager.builder().build();
        }

        @Bean
        ToolCallingManager secondToolCallingManager() {
            return DefaultToolCallingManager.builder().build();
        }

        @Bean
        LookupStockTools lookupStockTools() {
            return new LookupStockTools();
        }
    }
}
