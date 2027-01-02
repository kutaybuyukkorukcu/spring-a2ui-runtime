package com.kutaybuyukkorukcu.a2ui.runtime.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime.A2UiAgentFactsSurfaceRuntime;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.FactsThenComposeChatModel;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.LookupStockTools;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiSurfaceRuntime;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.function.FunctionToolCallback;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Creating the facts hop must not force {@code ToolCallingManager} into
 * existence while a host {@code ToolCallback} still needs the surface runtime.
 */
class A2UiAgentToolCallbackRuntimeCycleStartupTest {

    @Test
    void toolCallbackThatNeedsSurfaceRuntimeStartsWithAPlainChatClientBuilder() {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(CycleApp.class)
                .web(WebApplicationType.SERVLET)
                .properties("a2ui.agent.tools=lookupStock", "server.port=0")
                .run()) {
            assertThat(context.isActive()).isTrue();
            assertThat(context.getBean(A2UiSurfaceRuntime.class))
                    .isInstanceOf(A2UiAgentFactsSurfaceRuntime.class);
        }
    }

    @Configuration
    @EnableAutoConfiguration
    static class CycleApp {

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

        @Bean
        ToolCallback showDashboard(A2UiSurfaceRuntime runtime) {
            return FunctionToolCallback.builder("showDashboard", (Map<String, Object> in) -> runtime.toString())
                    .description("dashboard")
                    .inputType(Map.class)
                    .build();
        }
    }
}
