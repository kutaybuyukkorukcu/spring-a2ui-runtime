package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiJacksonModule;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiComposeExecutor;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiActionHandler;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiRuntimeMetrics;
import com.kutaybuyukkorukcu.a2ui.runtime.slot.A2UiSlotDeclaration;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.template.A2UiTemplateCustomizer;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.template.ExampleTextCardTemplate;
import org.mockito.Mockito;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Map;

@Configuration
@EnableAutoConfiguration
public class A2UiTestConfiguration {

    @Bean
    public ObjectMapper objectMapper() {
        return new ObjectMapper().registerModule(new A2UiJacksonModule());
    }

    @Bean
    public ChatModel chatModel() {
        ChatModel mockChatModel = Mockito.mock(ChatModel.class);
        ChatResponse chatResponse = Mockito.mock(ChatResponse.class);
        Mockito.when(mockChatModel.call(Mockito.any(Prompt.class))).thenReturn(chatResponse);
        return mockChatModel;
    }

    @Bean
    public ChatClient.Builder chatClientBuilder() {
        ChatClient.Builder builder = Mockito.mock(ChatClient.Builder.class);
        Mockito.when(builder.clone()).thenReturn(builder);
        Mockito.when(builder.defaultAdvisors(Mockito.any(Advisor.class))).thenReturn(builder);
        Mockito.when(builder.build()).thenReturn(Mockito.mock(ChatClient.class));
        return builder;
    }

    @Bean
    public A2UiRuntimeMetrics a2UiRuntimeMetrics() {
        return A2UiRuntimeMetrics.noop();
    }

    // The shared Mockito ChatClient is one thread. Overlap is covered by ParallelTwoHopTest
    // and A2UiAnthropicDynamicStreamIntegrationTest, which use the real pool.
    @Bean
    public A2UiComposeExecutor a2UiComposeExecutor() {
        return A2UiComposeExecutor.inline();
    }

    @Bean
    public List<A2UiActionHandler> actionHandlers() {
        return List.of();
    }

    @Bean
    public A2UiTemplateCustomizer exampleTextCardTemplateCustomizer() {
        return builder -> builder.register(ExampleTextCardTemplate.definition());
    }

    @Bean
    public A2UiSlotDeclaration kpiCardSlot() {
        return new A2UiSlotDeclaration(
                "kpi-card",
                List.of("Column", "Text"),
                "card",
                Map.of("caseId", "C-9"),
                null);
    }
}