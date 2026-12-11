package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiJacksonModule;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiAction;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiActionHandler;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiRuntimeMetrics;
import org.mockito.Mockito;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import java.util.List;

@Configuration
@EnableAutoConfiguration
public class A2UiActionTestConfiguration {

    @Bean
    public ObjectMapper objectMapper() {
        return new ObjectMapper().registerModule(new A2UiJacksonModule());
    }

    @Bean
    public ChatModel chatModel() {
        ChatModel mock = Mockito.mock(ChatModel.class);
        ChatResponse chatResponse = Mockito.mock(ChatResponse.class);
        Mockito.when(mock.call(Mockito.any(Prompt.class))).thenReturn(chatResponse);
        return mock;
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

    @Bean
    public A2UiActionHandler testActionHandler() {
        return new A2UiActionHandler() {
            @Override
            public boolean supports(A2UiAction userAction) {
                return true;
            }

            @Override
            public List<A2UiMessage> handle(A2UiAction userAction, String requestId) {
                return List.of();
            }
        };
    }

    @Bean
    public List<A2UiActionHandler> actionHandlers() {
        return List.of(testActionHandler());
    }
}