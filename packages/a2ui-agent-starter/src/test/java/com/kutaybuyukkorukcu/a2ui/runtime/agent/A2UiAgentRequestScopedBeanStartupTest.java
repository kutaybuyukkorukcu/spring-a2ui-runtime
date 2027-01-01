package com.kutaybuyukkorukcu.a2ui.runtime.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime.A2UiAgentFactsSurfaceRuntime;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.FactsThenComposeChatModel;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.support.LookupStockTools;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiSurfaceRuntime;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.context.annotation.RequestScope;

class A2UiAgentRequestScopedBeanStartupTest {

    @Test
    void requestScopedBeanDoesNotFailStartupWhenAllowListIsEmpty() {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(RequestScopedApp.class)
                .web(WebApplicationType.SERVLET)
                .properties("server.port=0")
                .run()) {
            assertThat(context.isActive()).isTrue();
            assertThat(context.getBean(A2UiSurfaceRuntime.class))
                    .isInstanceOf(A2UiAgentFactsSurfaceRuntime.class);
        }
    }

    @Configuration
    @EnableAutoConfiguration
    static class RequestScopedApp {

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
        @RequestScope
        RequestScopedMarker requestScopedMarker() {
            return new RequestScopedMarker();
        }
    }

    public static class RequestScopedMarker {
    }
}
