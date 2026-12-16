package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.integration;

import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool.A2UiDynamicTools;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool.A2UiDynamicTools;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SpringBootTest(classes = A2UiTestConfiguration.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@TestPropertySource(properties = {
        "a2ui.web.runtime.generation-mode=dynamic",
        "spring.ai.openai.chat.options.model=gpt-4.1"
})
class A2UiDynamicStreamIntegrationTest {

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private A2UiDynamicTools dynamicTools;

    @Autowired
    private ChatClient.Builder chatClientBuilder;

    private ChatClient chatClient;
    private ChatClient.ChatClientRequestSpec requestSpec;
    private ChatClient.CallResponseSpec callResponseSpec;

    @BeforeEach
    void setUp() {
        chatClient = mock(ChatClient.class);
        requestSpec = mock(ChatClient.ChatClientRequestSpec.class);
        callResponseSpec = mock(ChatClient.CallResponseSpec.class);

        when(chatClientBuilder.clone()).thenReturn(chatClientBuilder);
        when(chatClientBuilder.build()).thenReturn(chatClient);
        when(chatClient.prompt()).thenReturn(requestSpec);
        when(requestSpec.system(anyString())).thenReturn(requestSpec);
        when(requestSpec.user(anyString())).thenReturn(requestSpec);
        when(requestSpec.toolCallbacks(any(org.springframework.ai.tool.ToolCallback[].class))).thenReturn(requestSpec);
        when(requestSpec.toolContext(any())).thenReturn(requestSpec);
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
                dynamicTools.renderA2Ui(
                        "planner-surface",
                        "root",
                        List.of(
                                Map.of("id", "root", "component", "Column", "children", List.of("title"), "justify", "start"),
                                Map.of("id", "title", "component", "Text", "text", "KPI", "variant", "body")),
                        Map.of("metric", "42"),
                        context);
            }
            return callResponseSpec;
        }).when(requestSpec).call();
    }

    @Test
    void shouldStreamCreateSurfaceThenUpdates() {
        webTestClient.post()
                .uri("/a2ui/surface/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue(new A2UiSurfaceRequest("show a kpi dashboard", null, null))
                .exchange()
                .expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM)
                .expectBody(String.class)
                .value(body -> {
                    A2UiEmittedEnvelopeAssert.assertSse(body);
                    assertThat(body).contains("\"createSurface\"");
                    assertThat(body).contains("\"updateComponents\"");
                    assertThat(body).contains("\"updateDataModel\"");
                    assertThat(body).contains("[DONE]");
                    assertThat(body).doesNotContain("beginRendering");
                    assertThat(body).doesNotContain("surfaceUpdate");
                });
    }
}
