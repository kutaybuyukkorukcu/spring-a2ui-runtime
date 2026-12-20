package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiAction;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiEventName;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiJacksonModule;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiActionHandler;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiCallerScope;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiCallerScopeResolver;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * A host {@link A2UiCallerScopeResolver} bean replaces the servlet-principal default.
 */
@SpringBootTest(
        classes = A2UiCustomCallerScopeResolverTest.Config.class,
        webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class A2UiCustomCallerScopeResolverTest {

    private static final String EVENT_BODY = """
            {"version":"1.0","action":{"name":"submit","surfaceId":"main","sourceComponentId":"btn","timestamp":"2026-01-01T00:00:00Z","context":{"ticket":"a"}}}
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CountingHandler handler;

    @BeforeEach
    void reset() {
        handler.reset();
    }

    @Test
    void customResolverScopesReplayByCustomerHeader() throws Exception {
        MvcResult first = postAsCustomer("customer-a", "custom-key");
        MvcResult otherCustomer = postAsCustomer("customer-b", "custom-key");
        MvcResult retry = postAsCustomer("customer-a", "custom-key");

        assertThat(first.getResponse().getStatus()).isEqualTo(200);
        assertThat(otherCustomer.getResponse().getStatus()).isEqualTo(200);
        assertThat(retry.getResponse().getStatus()).isEqualTo(200);
        A2UiEmittedEnvelopeAssert.assertActionBody(first.getResponse().getContentAsString());
        A2UiEmittedEnvelopeAssert.assertActionBody(otherCustomer.getResponse().getContentAsString());
        assertThat(handler.handles.get()).isEqualTo(2);
        assertThat(runMarker(first)).isEqualTo("run-1");
        assertThat(runMarker(otherCustomer)).isEqualTo("run-2");
        assertThat(runMarker(retry)).isEqualTo("run-1");
    }

    private MvcResult postAsCustomer(String customerId, String idempotencyKey) throws Exception {
        return mockMvc.perform(post("/a2ui/actions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-A2UI-Idempotency-Key", idempotencyKey)
                        .header("X-Customer-Id", customerId)
                        .content(EVENT_BODY))
                .andExpect(status().isOk())
                .andReturn();
    }

    private String runMarker(MvcResult result) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return root.get(1).path("updateDataModel").path("value").path("run").asText();
    }

    static final class CountingHandler implements A2UiActionHandler {
        final AtomicInteger handles = new AtomicInteger();

        void reset() {
            handles.set(0);
        }

        @Override
        public Set<A2UiEventName> eventNames() {
            return Set.of(new A2UiEventName("submit"));
        }

        @Override
        public boolean supports(A2UiAction action) {
            return "submit".equals(action.name());
        }

        @Override
        public List<A2UiMessage> handle(A2UiAction action, String requestId) {
            int n = handles.incrementAndGet();
            return List.of(
                    new A2UiMessage.CreateSurface(
                            "main",
                            A2UiCatalogIds.BASIC_V1,
                            null,
                            List.of(new A2UiMessage.ComponentDefinition(
                                    "root", "Text", Map.of("text", "run-" + n, "variant", "body"))),
                            null),
                    new A2UiMessage.UpdateDataModel("main", "/", Map.of("run", "run-" + n)));
        }
    }

    static final class CustomerHeaderCallerScopeResolver implements A2UiCallerScopeResolver {
        @Override
        public A2UiCallerScope resolve(HttpServletRequest request) {
            String customerId = request.getHeader("X-Customer-Id");
            if (customerId == null || customerId.isBlank()) {
                return A2UiCallerScope.ANONYMOUS;
            }
            return A2UiCallerScope.named(customerId);
        }
    }

    @Configuration
    @EnableAutoConfiguration
    static class Config {

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper().registerModule(new A2UiJacksonModule());
        }

        @Bean
        ChatModel chatModel() {
            ChatModel mock = Mockito.mock(ChatModel.class);
            Mockito.when(mock.call(Mockito.any(Prompt.class))).thenReturn(Mockito.mock(ChatResponse.class));
            return mock;
        }

        @Bean
        ChatClient.Builder chatClientBuilder() {
            ChatClient.Builder builder = Mockito.mock(ChatClient.Builder.class);
            Mockito.when(builder.clone()).thenReturn(builder);
            Mockito.when(builder.defaultAdvisors(Mockito.any(Advisor.class))).thenReturn(builder);
            Mockito.when(builder.build()).thenReturn(Mockito.mock(ChatClient.class));
            return builder;
        }

        @Bean
        A2UiCallerScopeResolver customerHeaderCallerScopeResolver() {
            return new CustomerHeaderCallerScopeResolver();
        }

        @Bean
        CountingHandler countingHandler() {
            return new CountingHandler();
        }

        @Bean
        List<A2UiActionHandler> actionHandlers(CountingHandler countingHandler) {
            return List.of(countingHandler);
        }
    }
}
