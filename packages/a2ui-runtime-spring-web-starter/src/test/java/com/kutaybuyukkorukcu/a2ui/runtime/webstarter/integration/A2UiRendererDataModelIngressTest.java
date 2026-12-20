package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiAction;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiJacksonModule;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiRendererDataModel;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiActionHandler;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiRuntimeMetrics;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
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
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
        classes = A2UiRendererDataModelIngressTest.Config.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class A2UiRendererDataModelIngressTest {

    private static final String ACTION = """
            {"version":"1.0","action":{"name":"submit","surfaceId":"main","sourceComponentId":"btn-1","timestamp":"2026-01-01T00:00:00Z","context":{"note":"bound"}}}
            """;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CapturingHandler handler;

    @BeforeEach
    void reset() {
        handler.reset();
    }

    @Test
    void actionWithoutMetadataLeavesRendererDataModelAbsent() throws Exception {
        ResponseEntity<String> response = post(ACTION);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        A2UiEmittedEnvelopeAssert.assertActionBody(response.getBody());
        assertThat(handler.lastAction.get()).isNotNull();
        assertThat(handler.lastAction.get().context()).containsEntry("note", "bound");
        assertThat(handler.lastDataModel.get()).isNull();
        assertThat(handler.handleCalls.get()).isEqualTo(1);
    }

    @Test
    void actionWithMetadataExposesRendererDataModelToTheHandler() throws Exception {
        String body = """
                {"version":"1.0","action":{"name":"submit","surfaceId":"main","sourceComponentId":"btn-1","timestamp":"2026-01-01T00:00:00Z","context":{"note":"bound"}},"metadata":{"a2uiRendererDataModel":{"version":"1.0","surfaces":{"main":{"email":"a@example.com","qty":2}}}}}
                """;

        ResponseEntity<String> response = post(body);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        A2UiEmittedEnvelopeAssert.assertActionBody(response.getBody());
        assertThat(handler.lastAction.get().context()).containsEntry("note", "bound");
        A2UiRendererDataModel model = handler.lastDataModel.get();
        assertThat(model).isNotNull();
        assertThat(model.version()).isEqualTo("1.0");
        assertThat(model.surface("main")).containsEntry("email", "a@example.com");
        assertThat(handler.handleCalls.get()).isEqualTo(1);
    }

    @Test
    void actionWithNullFieldInRendererDataModelStillReachesTheHandler() throws Exception {
        String body = """
                {"version":"1.0","action":{"name":"submit","surfaceId":"main","sourceComponentId":"btn-1","timestamp":"2026-01-01T00:00:00Z","context":{"note":"bound"}},"metadata":{"a2uiRendererDataModel":{"version":"1.0","surfaces":{"main":{"email":null}}}}}
                """;

        ResponseEntity<String> response = post(body);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        A2UiRendererDataModel model = handler.lastDataModel.get();
        assertThat(model).isNotNull();
        assertThat(model.surface("main")).containsEntry("email", null);
        assertThat(handler.handleCalls.get()).isEqualTo(1);
    }

    @Test
    void malformedRendererDataModelIsInvalidClientEvent() throws Exception {
        String body = """
                {"version":"1.0","action":{"name":"submit","surfaceId":"main","sourceComponentId":"btn-1","timestamp":"2026-01-01T00:00:00Z","context":{}},"metadata":{"a2uiRendererDataModel":{"version":"1.0"}}}
                """;

        ResponseEntity<String> response = post(body);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        JsonNode error = objectMapper.readTree(response.getBody());
        assertThat(error.path("code").asText()).isEqualTo("INVALID_CLIENT_EVENT");
        assertThat(error.path("error").asText()).isNotBlank();
        assertThat(handler.handleCalls.get()).isZero();
    }

    @Test
    void metadataThatIsNotAnObjectIsInvalidClientEvent() throws Exception {
        String body = """
                {"version":"1.0","action":{"name":"submit","surfaceId":"main","sourceComponentId":"btn-1","timestamp":"2026-01-01T00:00:00Z","context":{}},"metadata":"nope"}
                """;

        ResponseEntity<String> response = post(body);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        JsonNode error = objectMapper.readTree(response.getBody());
        assertThat(error.path("code").asText()).isEqualTo("INVALID_CLIENT_EVENT");
        assertThat(handler.handleCalls.get()).isZero();
    }

    private ResponseEntity<String> post(String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-A2UI-Request-Id", "data-model-req");
        return restTemplate.postForEntity("/a2ui/actions", new HttpEntity<>(body, headers), String.class);
    }

    static final class CapturingHandler implements A2UiActionHandler {
        final AtomicReference<A2UiAction> lastAction = new AtomicReference<>();
        final AtomicReference<A2UiRendererDataModel> lastDataModel = new AtomicReference<>();
        final java.util.concurrent.atomic.AtomicInteger handleCalls = new java.util.concurrent.atomic.AtomicInteger();

        void reset() {
            lastAction.set(null);
            lastDataModel.set(null);
            handleCalls.set(0);
        }

        @Override
        public boolean supports(A2UiAction action) {
            return true;
        }

        @Override
        public List<A2UiMessage> handle(A2UiAction action, String requestId) {
            lastAction.set(action);
            handleCalls.incrementAndGet();
            return List.of();
        }

        @Override
        public List<A2UiMessage> handle(A2UiAction action, String requestId, A2UiRendererDataModel rendererDataModel) {
            lastDataModel.set(rendererDataModel);
            return handle(action, requestId);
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
            ChatResponse chatResponse = Mockito.mock(ChatResponse.class);
            Mockito.when(mock.call(Mockito.any(Prompt.class))).thenReturn(chatResponse);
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
        A2UiRuntimeMetrics a2UiRuntimeMetrics() {
            return A2UiRuntimeMetrics.noop();
        }

        @Bean
        CapturingHandler capturingHandler() {
            return new CapturingHandler();
        }

        @Bean
        List<A2UiActionHandler> actionHandlers(CapturingHandler capturingHandler) {
            return List.of(capturingHandler);
        }
    }
}
