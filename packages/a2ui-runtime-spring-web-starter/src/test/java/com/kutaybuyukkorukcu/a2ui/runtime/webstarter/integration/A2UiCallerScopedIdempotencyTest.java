package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogContribution;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiAction;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiEventName;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiFunctionId;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiFunctionResult;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiJacksonModule;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiActionHandler;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiAgentFunction;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiAgentFunctionRequest;
import java.security.Principal;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Ingress replay is per caller. Two authenticated principals that reuse the same
 * event idempotency key or the same {@code functionCallId} each run their own work.
 */
@SpringBootTest(
        classes = A2UiCallerScopedIdempotencyTest.Config.class,
        webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class A2UiCallerScopedIdempotencyTest {

    private static final String HOST = "https://example.com/catalogs/host/1.0";
    private static final String EVENT_BODY = """
            {"version":"1.0","action":{"name":"submit","surfaceId":"main","sourceComponentId":"btn","timestamp":"2026-01-01T00:00:00Z","context":{"ticket":"a"}}}
            """;
    private static final String OTHER_EVENT_BODY = """
            {"version":"1.0","action":{"name":"submit","surfaceId":"main","sourceComponentId":"btn","timestamp":"2026-01-01T00:00:00Z","context":{"ticket":"b"}}}
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CountingHandler handler;

    @Autowired
    private CountingFunction function;

    @BeforeEach
    void reset() {
        handler.reset();
        function.reset();
    }

    @Test
    void twoPrincipalsWithTheSameEventKeyEachRunAndDoNotShareAResult() throws Exception {
        MvcResult alice = postEvent("alice", "shared-event-key", EVENT_BODY);
        MvcResult bob = postEvent("bob", "shared-event-key", EVENT_BODY);

        assertThat(alice.getResponse().getStatus()).isEqualTo(200);
        assertThat(bob.getResponse().getStatus()).isEqualTo(200);
        A2UiEmittedEnvelopeAssert.assertActionBody(alice.getResponse().getContentAsString());
        A2UiEmittedEnvelopeAssert.assertActionBody(bob.getResponse().getContentAsString());
        assertThat(handler.handles.get()).isEqualTo(2);
        assertThat(runMarker(alice)).isEqualTo("run-1");
        assertThat(runMarker(bob)).isEqualTo("run-2");
        assertThat(bob.getResponse().getContentAsString())
                .isNotEqualTo(alice.getResponse().getContentAsString());
    }

    @Test
    void twoPrincipalsWithTheSameFunctionCallIdEachRunAndDoNotShareAResult() throws Exception {
        MvcResult alice = postFunction("alice", "c-shared");
        MvcResult bob = postFunction("bob", "c-shared");

        assertThat(alice.getResponse().getStatus()).isEqualTo(200);
        assertThat(bob.getResponse().getStatus()).isEqualTo(200);
        A2UiEmittedEnvelopeAssert.assertActionBody(alice.getResponse().getContentAsString());
        A2UiEmittedEnvelopeAssert.assertActionBody(bob.getResponse().getContentAsString());
        assertThat(function.invokes.get()).isEqualTo(2);
        assertThat(functionValue(alice)).isEqualTo("run-1");
        assertThat(functionValue(bob)).isEqualTo("run-2");
        assertThat(bob.getResponse().getContentAsString())
                .isNotEqualTo(alice.getResponse().getContentAsString());
    }

    @Test
    void samePrincipalRetryingTheSameEventKeyReplaysWithoutASecondHandle() throws Exception {
        MvcResult first = postEvent("alice", "alice-retry-key", EVENT_BODY);
        MvcResult retry = postEvent("alice", "alice-retry-key", EVENT_BODY);

        assertThat(first.getResponse().getStatus()).isEqualTo(200);
        assertThat(retry.getResponse().getStatus()).isEqualTo(200);
        assertThat(handler.handles.get()).isEqualTo(1);
        assertThat(runMarker(retry)).isEqualTo(runMarker(first));
        assertThat(runMarker(first)).isEqualTo("run-1");
    }

    @Test
    void anonymousCallersStillDedupeAmongThemselves() throws Exception {
        MvcResult first = postEvent(null, "anon-key", EVENT_BODY);
        MvcResult second = postEvent(null, "anon-key", EVENT_BODY);

        assertThat(first.getResponse().getStatus()).isEqualTo(200);
        assertThat(second.getResponse().getStatus()).isEqualTo(200);
        assertThat(handler.handles.get()).isEqualTo(1);
        assertThat(runMarker(second)).isEqualTo(runMarker(first));
    }

    @Test
    void samePrincipalRetryingTheSameFunctionCallIdReplaysWithoutASecondInvoke() throws Exception {
        MvcResult first = postFunction("alice", "c-alice-retry");
        MvcResult retry = postFunction("alice", "c-alice-retry");

        assertThat(first.getResponse().getStatus()).isEqualTo(200);
        assertThat(retry.getResponse().getStatus()).isEqualTo(200);
        assertThat(function.invokes.get()).isEqualTo(1);
        assertThat(functionValue(retry)).isEqualTo(functionValue(first));
        assertThat(functionValue(first)).isEqualTo("run-1");
    }

    @Test
    void anonymousFunctionCallersStillDedupeAmongThemselves() throws Exception {
        MvcResult first = postFunction(null, "c-anon");
        MvcResult second = postFunction(null, "c-anon");

        assertThat(first.getResponse().getStatus()).isEqualTo(200);
        assertThat(second.getResponse().getStatus()).isEqualTo(200);
        assertThat(function.invokes.get()).isEqualTo(1);
        assertThat(functionValue(second)).isEqualTo(functionValue(first));
    }

    @Test
    void principalNamedAnonymousDoesNotShareTheUnauthenticatedBucket() throws Exception {
        MvcResult unauthenticated = postEvent(null, "anon-named-key", EVENT_BODY);
        MvcResult namedAnonymous = postEvent("anonymous", "anon-named-key", EVENT_BODY);

        assertThat(unauthenticated.getResponse().getStatus()).isEqualTo(200);
        assertThat(namedAnonymous.getResponse().getStatus()).isEqualTo(200);
        assertThat(handler.handles.get()).isEqualTo(2);
        assertThat(runMarker(unauthenticated)).isEqualTo("run-1");
        assertThat(runMarker(namedAnonymous)).isEqualTo("run-2");
        assertThat(namedAnonymous.getResponse().getContentAsString())
                .isNotEqualTo(unauthenticated.getResponse().getContentAsString());
    }

    @Test
    void otherPrincipalReusingAKeyWithADifferentPayloadRunsInsteadOfLeakingAConflict() throws Exception {
        MvcResult alice = postEvent("alice", "leak-key", EVENT_BODY);
        MvcResult bob = postEvent("bob", "leak-key", OTHER_EVENT_BODY);

        assertThat(alice.getResponse().getStatus()).isEqualTo(200);
        assertThat(bob.getResponse().getStatus()).isEqualTo(200);
        assertThat(handler.handles.get()).isEqualTo(2);
        assertThat(runMarker(bob)).isEqualTo("run-2");
        assertThat(bob.getResponse().getContentAsString()).doesNotContain("INVALID_CLIENT_EVENT");
    }

    private MvcResult postEvent(String principal, String idempotencyKey, String body) throws Exception {
        var request = post("/a2ui/actions")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-A2UI-Idempotency-Key", idempotencyKey)
                .content(body);
        if (principal != null) {
            request = request.with(principalNamed(principal));
        }
        return mockMvc.perform(request).andExpect(status().is2xxSuccessful()).andReturn();
    }

    private MvcResult postFunction(String principal, String functionCallId) throws Exception {
        String body = """
                {"version":"1.0","callAgentFunction":{"surfaceId":"main","functionCallId":"%s","callFunction":{"@call":"quote","catalogId":"%s","args":{}}}}
                """.formatted(functionCallId, HOST);
        var request = post("/a2ui/actions").contentType(MediaType.APPLICATION_JSON).content(body);
        if (principal != null) {
            request = request.with(principalNamed(principal));
        }
        return mockMvc.perform(request).andExpect(status().is2xxSuccessful()).andReturn();
    }

    private String runMarker(MvcResult result) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return root.get(1).path("updateDataModel").path("value").path("run").asText();
    }

    private String functionValue(MvcResult result) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return root.get(0).path("agentFunctionResponse").path("value").asText();
    }

    private static RequestPostProcessor principalNamed(String name) {
        return request -> {
            request.setUserPrincipal((Principal) () -> name);
            return request;
        };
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

    static final class CountingFunction implements A2UiAgentFunction {
        final AtomicInteger invokes = new AtomicInteger();

        void reset() {
            invokes.set(0);
        }

        @Override
        public A2UiFunctionId id() {
            return new A2UiFunctionId(HOST, "quote");
        }

        @Override
        public A2UiFunctionResult invoke(A2UiAgentFunctionRequest request) {
            return new A2UiFunctionResult.Ok("run-" + invokes.incrementAndGet());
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
        A2UiCatalogContribution hostCatalog() {
            return new A2UiCatalogContribution() {
                @Override
                public String catalogId() {
                    return HOST;
                }

                @Override
                public Map<String, Map<String, Object>> componentSchemas() {
                    return Map.of("Note", Map.of("type", "object"));
                }

                @Override
                public Map<String, Map<String, Object>> functions() {
                    return Map.of("quote", Map.of("allowedCallers", "rendererOrAgent"));
                }
            };
        }

        @Bean
        CountingHandler countingHandler() {
            return new CountingHandler();
        }

        @Bean
        List<A2UiActionHandler> actionHandlers(CountingHandler countingHandler) {
            return List.of(countingHandler);
        }

        @Bean
        CountingFunction countingFunction() {
            return new CountingFunction();
        }
    }
}
