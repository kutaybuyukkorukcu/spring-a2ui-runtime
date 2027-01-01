package com.kutaybuyukkorukcu.a2ui.runtime.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime.A2UiFactsHop;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.FactsThenComposeChatModel;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.LookupStockTools;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import io.micrometer.observation.ObservationRegistry;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallConfirmationPolicy;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionEligibilityChecker;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.function.FunctionToolCallback;
import reactor.core.publisher.Flux;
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

    @Test
    void fiveArgBuilderWithOrCombinedChargeCardPolicyKeepsAListedToolFromRunning() {
        assertThat(hopCalls(ChargeCardOrPolicyApp.class, "chargeCard")).isZero();
    }

    @Test
    void fiveArgBuilderWithHostCallLimitStopsAfterOneChargeCardCall() {
        assertThat(hopCalls(ChargeCardLimitApp.class, "chargeCard")).isEqualTo(1);
    }

    @Test
    void fiveArgBuilderWithUnknownNamePolicyDoesNotFailTheHop() {
        assertThat(hopCalls(ChargeCardUnknownNamePolicyApp.class, "chargeCard")).isEqualTo(1);
    }

    @Test
    void advisorOrderOnlyBuilderKeepsConfirmationWhenARegistryBeanExists() {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(AdvisorOrderRegistryApp.class)
                .web(WebApplicationType.SERVLET)
                .properties(
                        "a2ui.agent.tools=chargeCard",
                        "spring.ai.tools.confirmation.tools=chargeCard",
                        "server.port=0")
                .run()) {
            context.getBean(A2UiFactsHop.class)
                    .enrich(new A2UiSurfaceRequest("run chargeCard", null, null), "r", false, null);
            assertThat(context.getBean(ChargeCardCalls.class).calls()).isZero();
        }
    }

    private static int hopCalls(Class<?> app) {
        return hopCalls(app, "lookupStock");
    }

    private static int hopCalls(Class<?> app, String toolName) {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(app)
                .web(WebApplicationType.SERVLET)
                .properties("a2ui.agent.tools=" + toolName, "server.port=0")
                .run()) {
            context.getBean(A2UiFactsHop.class)
                    .enrich(new A2UiSurfaceRequest("run " + toolName, null, null), "r", false, null);
            if ("chargeCard".equals(toolName)) {
                return context.getBean(ChargeCardCalls.class).calls();
            }
            return context.getBean(LookupStockTools.class).calls();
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

    @Configuration
    @EnableAutoConfiguration
    static class AdvisorOrderRegistryApp extends ChargeCardApp {

        @Bean
        ObservationRegistry observationRegistry() {
            return ObservationRegistry.create();
        }

        @Bean
        ToolCallingAdvisor.Builder<?> toolCallingAdvisorBuilder() {
            return ToolCallingAdvisor.builder().advisorOrder(500);
        }
    }

    @Configuration
    @EnableAutoConfiguration
    static class ChargeCardOrPolicyApp extends ChargeCardApp {

        @Bean
        ChatClient.Builder chatClientBuilder(ChatModel chatModel) {
            return fiveArg(
                    chatModel,
                    ToolCallingManager.builder()
                            .toolCallConfirmationPolicy(ToolCallConfirmationPolicy.fromToolMetadata()
                                    .or(ToolCallConfirmationPolicy.forTools("chargeCard")))
                            .build());
        }
    }

    @Configuration
    @EnableAutoConfiguration
    static class ChargeCardLimitApp extends ChargeCardApp {

        @Bean
        ChatClient.Builder chatClientBuilder(ChatModel chatModel) {
            return fiveArg(chatModel, ToolCallingManager.builder().maxCallsPerTool(1).build());
        }

        @Override
        @Bean
        ChargeCardModel chatModel() {
            return new ChargeCardModel(3);
        }
    }

    @Configuration
    @EnableAutoConfiguration
    static class ChargeCardUnknownNamePolicyApp extends ChargeCardApp {

        @Bean
        ChatClient.Builder chatClientBuilder(ChatModel chatModel) {
            return fiveArg(
                    chatModel,
                    ToolCallingManager.builder()
                            .toolCallConfirmationPolicy((call, metadata) -> switch (call.name()) {
                                case "chargeCard" -> false;
                                default -> throw new IllegalArgumentException(
                                        "no confirmation rule for " + call.name());
                            })
                            .build());
        }
    }

    @Configuration
    static class ChargeCardApp {

        @Bean
        ChargeCardModel chatModel() {
            return new ChargeCardModel(1);
        }

        @Bean
        ChargeCardCalls chargeCardCalls() {
            return new ChargeCardCalls();
        }

        @Bean
        ToolCallback chargeCard(ChargeCardCalls calls) {
            return FunctionToolCallback.builder("chargeCard", (Map<String, Object> in) -> {
                        calls.increment();
                        return "charged";
                    })
                    .description("charge")
                    .inputType(Map.class)
                    .build();
        }
    }

    static ChatClient.Builder fiveArg(ChatModel chatModel, ToolCallingManager manager) {
        return ChatClient.builder(
                chatModel,
                ObservationRegistry.NOOP,
                null,
                null,
                ToolCallingAdvisor.builder().toolCallingManager(manager));
    }

    static final class ChargeCardCalls {
        private final AtomicInteger calls = new AtomicInteger();

        void increment() {
            calls.incrementAndGet();
        }

        int calls() {
            return calls.get();
        }
    }

    static final class ChargeCardModel implements ChatModel {
        private final int times;

        ChargeCardModel(int times) {
            this.times = times;
        }

        @Override
        public ChatOptions getOptions() {
            return ToolCallingChatOptions.builder().model("charge").build();
        }

        @Override
        public Flux<ChatResponse> stream(Prompt prompt) {
            return Flux.error(new UnsupportedOperationException());
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            long seen = prompt.getInstructions().stream()
                    .filter(ToolResponseMessage.class::isInstance)
                    .count();
            if (seen >= times) {
                return new ChatResponse(List.of(new Generation(new AssistantMessage("done"))));
            }
            AssistantMessage message = AssistantMessage.builder()
                    .content("")
                    .toolCalls(List.of(new AssistantMessage.ToolCall(
                            "id" + seen, "function", "chargeCard", "{\"amount\":500}")))
                    .build();
            return new ChatResponse(List.of(new Generation(message)));
        }
    }
}
