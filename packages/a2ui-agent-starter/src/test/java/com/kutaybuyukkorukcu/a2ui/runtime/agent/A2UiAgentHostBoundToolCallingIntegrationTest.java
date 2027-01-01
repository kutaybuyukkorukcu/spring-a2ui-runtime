package com.kutaybuyukkorukcu.a2ui.runtime.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime.A2UiFactsHop;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.FactsThenComposeChatModel;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.LookupStockTools;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.model.tool.ToolCallConfirmationPolicy;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionEligibilityChecker;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * A manager or checker the host bound to {@code ChatClient.Builder} must still
 * apply on the facts hop, even when Spring AI also registered unique beans.
 */
class A2UiAgentHostBoundToolCallingIntegrationTest {

    @Test
    void advisorBuilderBeanWithConfirmingManagerKeepsAListedToolFromRunning() {
        assertThat(hopCalls(AdvisorBuilderBeanApp.class)).isZero();
    }

    @Test
    void fiveArgBuilderWithConfirmingManagerKeepsAListedToolFromRunning() {
        assertThat(hopCalls(FiveArgApp.class)).isZero();
    }

    @Test
    void builderCheckerBeatsADifferentUniqueCheckerBean() {
        assertThat(hopCalls(BuilderCheckerApp.class)).isZero();
    }

    private static int hopCalls(Class<?> app) {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(app)
                .web(WebApplicationType.SERVLET)
                .properties("a2ui.agent.tools=lookupStock", "server.port=0")
                .run()) {
            LookupStockTools tools = context.getBean(LookupStockTools.class);
            context.getBean(A2UiFactsHop.class)
                    .enrich(new A2UiSurfaceRequest("Show stock for sku A1", null, null), "r", false, null);
            return tools.calls();
        }
    }

    static ToolCallingManager confirmingManager() {
        return ToolCallingManager.builder()
                .toolCallConfirmationPolicy(ToolCallConfirmationPolicy.forTools("lookupStock"))
                .build();
    }

    @Configuration
    @EnableAutoConfiguration
    static class BaseApp {

        @Bean
        FactsThenComposeChatModel chatModel() {
            return new FactsThenComposeChatModel();
        }

        @Bean
        LookupStockTools lookupStockTools() {
            return new LookupStockTools();
        }
    }

    @Configuration
    @EnableAutoConfiguration
    static class AdvisorBuilderBeanApp extends BaseApp {

        @Bean
        ToolCallingAdvisor.Builder<?> toolCallingAdvisorBuilder() {
            return ToolCallingAdvisor.builder().toolCallingManager(confirmingManager());
        }
    }

    @Configuration
    @EnableAutoConfiguration
    static class FiveArgApp extends BaseApp {

        @Bean
        ChatClient.Builder chatClientBuilder(ChatModel chatModel) {
            return ChatClient.builder(
                    chatModel,
                    ObservationRegistry.NOOP,
                    null,
                    null,
                    ToolCallingAdvisor.builder().toolCallingManager(confirmingManager()));
        }
    }

    @Configuration
    @EnableAutoConfiguration
    static class BuilderCheckerApp extends BaseApp {

        @Bean
        ToolExecutionEligibilityChecker uniqueChecker() {
            return response -> response != null && response.hasToolCalls();
        }

        @Bean
        ChatClient.Builder chatClientBuilder(ChatModel chatModel) {
            return ChatClient.builder(
                    chatModel,
                    ObservationRegistry.NOOP,
                    null,
                    null,
                    ToolCallingAdvisor.builder().toolExecutionEligibilityChecker(response -> false));
        }
    }
}
