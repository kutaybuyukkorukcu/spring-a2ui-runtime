package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.verification;

import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.integration.A2UiEmittedEnvelopeAssert;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.integration.A2UiTestConfiguration;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool.A2UiDynamicTools;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool.A2UiDynamicTools;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Each accepted stored payload drives {@code POST /a2ui/surface/stream}.
 * {@code stream-basic-card} was not ported.
 */
@SpringBootTest(classes = A2UiTestConfiguration.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@TestPropertySource(properties = {
        "a2ui.web.runtime.generation-mode=dynamic",
        "spring.ai.openai.chat.options.model=gpt-4.1"
})
class StoredModelResponseStreamIntegrationTest {

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private A2UiDynamicTools dynamicTools;

    @Autowired
    private ChatClient.Builder chatClientBuilder;

    private final AtomicReference<ModelResponseFixture.RenderPayload> payload = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        ChatClient chatClient = mock(ChatClient.class);
        ChatClient.ChatClientRequestSpec requestSpec = mock(ChatClient.ChatClientRequestSpec.class);
        ChatClient.CallResponseSpec callResponseSpec = mock(ChatClient.CallResponseSpec.class);

        when(chatClientBuilder.clone()).thenReturn(chatClientBuilder);
        when(chatClientBuilder.build()).thenReturn(chatClient);
        when(chatClient.prompt()).thenReturn(requestSpec);
        when(requestSpec.system(anyString())).thenReturn(requestSpec);
        when(requestSpec.user(anyString())).thenReturn(requestSpec);
        when(requestSpec.toolCallbacks(any(org.springframework.ai.tool.ToolCallback[].class))).thenReturn(requestSpec);
        when(requestSpec.options(any())).thenReturn(requestSpec);
        when(callResponseSpec.content()).thenReturn("ok");
        when(requestSpec.stream()).thenThrow(new UnsupportedOperationException("streaming is not supported"));

        AtomicReference<ToolCallback> tool = new AtomicReference<>();
        AtomicReference<Map<String, Object>> toolContextRef = new AtomicReference<>();
        when(requestSpec.toolCallbacks(any(ToolCallback.class))).thenAnswer(invocation -> {
            tool.set(invocation.getArgument(0));
            return requestSpec;
        });
        when(requestSpec.toolContext(any())).thenAnswer(invocation -> {
            toolContextRef.set(invocation.getArgument(0));
            return requestSpec;
        });
        doAnswer(invocation -> {
            ToolContext context = new ToolContext(toolContextRef.get());
            ToolCallback callback = tool.get();
            if (callback != null
                    && A2UiDynamicTools.GENERATE_TOOL_NAME.equals(callback.getToolDefinition().name())) {
                dynamicTools.generateA2Ui(context);
            } else {
                ModelResponseFixture.RenderPayload stored = payload.get();
                dynamicTools.renderA2Ui(
                        stored.surfaceId(),
                        stored.root(),
                        stored.components(),
                        stored.data(),
                        context);
            }
            return callResponseSpec;
        }).when(requestSpec).call();
    }

    @Test
    void shouldStreamEveryAcceptedStoredPayload() throws IOException {
        ModelResponseFixture flat = ModelResponseFixtureSupport.load("flat-adjacency");
        stream(flat.prompt(), flat.renderSequence().get(0), "Line one", "Line two");

        ModelResponseFixture action = ModelResponseFixtureSupport.load("with-action");
        stream(action.prompt(), action.renderSequence().get(0), "submit", "Submit");

        ModelResponseFixture retry = ModelResponseFixtureSupport.load("retry-then-valid");
        stream(retry.prompt(), retry.renderSequence().get(1), "Submit");
    }

    private void stream(String prompt, ModelResponseFixture.RenderPayload stored, String... snippets) {
        payload.set(stored);
        webTestClient.post()
                .uri("/a2ui/surface/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue(new A2UiSurfaceRequest(prompt, null, null))
                .exchange()
                .expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM)
                .expectBody(String.class)
                .value(body -> {
                    A2UiEmittedEnvelopeAssert.assertSse(body);
                    assertThat(body).contains("\"createSurface\"");
                    assertThat(body).contains("\"updateComponents\"");
                    assertThat(body).contains("[DONE]");
                    assertThat(body).doesNotContain("beginRendering");
                    assertThat(body).doesNotContain("surfaceUpdate");
                    for (String snippet : snippets) {
                        assertThat(body).contains(snippet);
                    }
                });
    }
}
