package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.integration;

import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceErrorCodes;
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

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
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
class A2UiSlotStreamIntegrationTest {

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private A2UiDynamicTools dynamicTools;

    @Autowired
    private ChatClient.Builder chatClientBuilder;

    private ChatClient chatClient;
    private ChatClient.ChatClientRequestSpec requestSpec;
    private ChatClient.CallResponseSpec callResponseSpec;
    private final AtomicInteger plannerCalls = new AtomicInteger();
    private final AtomicReference<List<Map<String, Object>>> plannerComponents = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        plannerCalls.set(0);
        plannerComponents.set(List.of(
                Map.of("id", "root", "component", "Column", "children", List.of("title"), "justify", "start"),
                Map.of("id", "title", "component", "Text", "text", "KPI", "variant", "body")));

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
                plannerCalls.incrementAndGet();
                dynamicTools.renderA2Ui(
                        "planner-surface",
                        "root",
                        plannerComponents.get(),
                        Map.of("metric", "42"),
                        context);
            }
            return callResponseSpec;
        }).when(requestSpec).call();
    }

    @Test
    void requestWithoutSlotStillStreamsTheStubbedSurface() {
        webTestClient.post()
                .uri("/a2ui/surface/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue("""
                        {"content":"show a kpi dashboard"}
                        """)
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> {
                    A2UiEmittedEnvelopeAssert.assertSse(body);
                    assertThat(body).contains("\"createSurface\"");
                    assertThat(body).contains("\"component\":\"Column\"");
                    assertThat(body).contains("\"metric\":\"42\"");
                    assertThat(body).contains("[DONE]");
                    assertThat(body).doesNotContain("event:error");
                });
    }

    @Test
    void slotRejectsComponentsOutsideTheAllowedSubsetWithoutRetry() {
        webTestClient.post()
                .uri("/a2ui/surface/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue("""
                        {
                          "content": "show a kpi dashboard",
                          "slot": {
                            "id": "kpi-card",
                            "allowedComponents": ["Text"]
                          }
                        }
                        """)
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> {
                    A2UiEmittedEnvelopeAssert.assertSse(body);
                    assertThat(body).contains("event:error");
                    assertThat(body).contains(SurfaceErrorCodes.COMPONENT_NOT_ALLOWED);
                    assertThat(body).doesNotContain("\"createSurface\"");
                    assertThat(body).contains("[DONE]");
                });

        assertThat(plannerCalls.get()).isEqualTo(1);
    }

    @Test
    void slotIdLoadsTheRegisteredDeclarationAndBindsItsData() {
        webTestClient.post()
                .uri("/a2ui/surface/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue("""
                        {
                          "content": "show a kpi dashboard",
                          "slotId": "kpi-card"
                        }
                        """)
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> {
                    A2UiEmittedEnvelopeAssert.assertSse(body);
                    assertThat(body).contains("\"caseId\":\"C-9\"");
                    assertThat(body).doesNotContain("event:error");
                    assertThat(body).contains("[DONE]");
                });
    }

    @Test
    void slotDataBindsIntoTheSurfaceDataModel() {
        webTestClient.post()
                .uri("/a2ui/surface/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue("""
                        {
                          "content": "show a kpi dashboard",
                          "slot": {
                            "id": "kpi-card",
                            "allowedComponents": ["Column", "Text"],
                            "shape": "card",
                            "data": { "caseId": "C-9" }
                          }
                        }
                        """)
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> {
                    A2UiEmittedEnvelopeAssert.assertSse(body);
                    assertThat(body).contains("\"createSurface\"");
                    assertThat(body).contains("\"updateDataModel\"");
                    assertThat(body).contains("\"caseId\":\"C-9\"");
                    assertThat(body).contains("\"metric\":\"42\"");
                    assertThat(body).doesNotContain("event:error");
                    assertThat(body).contains("[DONE]");
                });
    }
}
