package com.kutaybuyukkorukcu.a2ui.runtime.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime.A2UiAgentFactsSurfaceRuntime;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.LookupStockTools;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiSurfaceRuntime;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * A host whose {@code ChatModel} comes from Spring AI's OpenAI auto-configuration
 * must still activate the facts hop.
 */
class A2UiAgentOpenAiChatModelStartupTest {

    @Test
    void openAiAutoConfiguredChatModelWrapsCompose() {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(OpenAiApp.class)
                .web(WebApplicationType.SERVLET)
                .properties(
                        "a2ui.agent.tools=lookupStock",
                        "server.port=0")
                .run(
                        "--spring.ai.model.chat=openai",
                        "--spring.ai.openai.api-key=sk-probe")) {
            assertThat(context.getBeansOfType(ChatModel.class)).isNotEmpty();
            assertThat(context.getBean(A2UiSurfaceRuntime.class))
                    .isInstanceOf(A2UiAgentFactsSurfaceRuntime.class);
        }
    }

    @Test
    void unknownAllowListNameFailsStartupWithOpenAiAutoConfiguredChatModel() {
        assertThatThrownBy(() -> {
                    try (ConfigurableApplicationContext ignored = new SpringApplicationBuilder(OpenAiApp.class)
                            .web(WebApplicationType.SERVLET)
                            .properties(
                                    "a2ui.agent.tools=notARealTool",
                                    "server.port=0")
                            .run(
                                    "--spring.ai.model.chat=openai",
                                    "--spring.ai.openai.api-key=sk-probe")) {
                        // Context must not start.
                    }
                })
                .hasStackTraceContaining("notARealTool");
    }

    @Configuration
    @EnableAutoConfiguration
    static class OpenAiApp {

        @Bean
        LookupStockTools lookupStockTools() {
            return new LookupStockTools();
        }
    }
}
