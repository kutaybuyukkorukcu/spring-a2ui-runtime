package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogRegistry;
import com.kutaybuyukkorukcu.a2ui.runtime.starter.policy.A2UiProviderResolver;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.validation.A2UiMessageValidator;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceErrorCodes;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceExecutionException;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.prompt.DynamicA2UiPromptProvider;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiRuntimeMetrics;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiRuntimeEventCollector;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.surface.A2UiDynamicAssemblyService;
import com.kutaybuyukkorukcu.a2ui.runtime.surface.A2UiDynamicComponentNormalizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.mock.env.MockEnvironment;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class A2UiDynamicToolsTest {

    private ChatClient.Builder builder;
    private ChatClient chatClient;
    private ChatClient.ChatClientRequestSpec requestSpec;
    private ChatClient.CallResponseSpec callResponseSpec;
    private A2UiRuntimeMetrics runtimeMetrics;
    private A2UiDynamicTools dynamicTools;

    @BeforeEach
    void setUp() {
        builder = mock(ChatClient.Builder.class);
        chatClient = mock(ChatClient.class);
        requestSpec = mock(ChatClient.ChatClientRequestSpec.class);
        callResponseSpec = mock(ChatClient.CallResponseSpec.class);
        runtimeMetrics = mock(A2UiRuntimeMetrics.class);

        A2UiDynamicAssemblyService assemblyService = new A2UiDynamicAssemblyService(
                new A2UiDynamicComponentNormalizer(),
                new A2UiMessageValidator());
        dynamicTools = new A2UiDynamicTools(
                builder,
                List.of(),
                new DynamicA2UiPromptProvider(),
                assemblyService,
                runtimeMetrics,
                A2UiCatalogRegistry.shared(),
                new A2UiProviderResolver(new MockEnvironment()
                        .withProperty("spring.ai.openai.chat.options.model", "gpt-4.1")));

        when(builder.clone()).thenReturn(builder);
        when(builder.defaultAdvisors(any(org.springframework.ai.chat.client.advisor.api.Advisor.class)))
                .thenReturn(builder);
        when(builder.build()).thenReturn(chatClient);
        when(chatClient.prompt()).thenReturn(requestSpec);
        when(requestSpec.system(anyString())).thenReturn(requestSpec);
        when(requestSpec.user(anyString())).thenReturn(requestSpec);
        when(requestSpec.toolCallbacks(any(org.springframework.ai.tool.ToolCallback.class))).thenReturn(requestSpec);
        when(requestSpec.toolCallbacks(any(org.springframework.ai.tool.ToolCallback[].class))).thenReturn(requestSpec);
        when(requestSpec.toolContext(any())).thenReturn(requestSpec);
        when(requestSpec.options(any())).thenReturn(requestSpec);
        when(callResponseSpec.content()).thenReturn("ok");
    }

    @Test
    void shouldRetryPlannerOnceAfterValidationFailureThenSucceed() throws Exception {
        AtomicInteger plannerCalls = new AtomicInteger();
        AtomicReference<Map<String, Object>> toolContextRef = new AtomicReference<>();
        List<String> userPrompts = new ArrayList<>();
        when(requestSpec.user(anyString())).thenAnswer(invocation -> {
            userPrompts.add(invocation.getArgument(0));
            return requestSpec;
        });
        when(requestSpec.toolContext(any())).thenAnswer(invocation -> {
            toolContextRef.set(invocation.getArgument(0));
            return requestSpec;
        });
        when(requestSpec.call()).thenAnswer(invocation -> {
            int attempt = plannerCalls.incrementAndGet();
            ToolContext renderContext = new ToolContext(toolContextRef.get());
            if (attempt == 1) {
                dynamicTools.renderA2Ui(
                        "planner-surface",
                        "root",
                        List.of(Map.of("id", "root", "component", "NotARealComponent", "text", "bad")),
                        null,
                        renderContext);
            } else {
                dynamicTools.renderA2Ui(
                        "planner-surface",
                        "root",
                        List.of(
                                Map.of("id", "root", "component", "Column", "children", List.of("title")),
                                Map.of("id", "title", "component", "Text", "text", "Hello", "variant", "body")),
                        Map.of("heading", "Hello"),
                        renderContext);
            }
            return callResponseSpec;
        });

        DynamicRenderSession session = new DynamicRenderSession(
                "main", A2UiCatalogIds.BASIC_V1, "show a dashboard", null, A2UiRuntimeEventCollector.DISABLED);
        ToolContext toolContext = new ToolContext(Map.of(A2UiDynamicTools.SESSION_CONTEXT_KEY, session));

        String result = dynamicTools.generateA2Ui(toolContext);

        assertThat(result).isEqualTo("Generated A2UI surface");
        assertThat(plannerCalls.get()).isEqualTo(2);
        assertThat(userPrompts).hasSize(2);
        assertThat(userPrompts.get(0)).doesNotContain("VALIDATION_FAILED");
        String feedback = userPrompts.get(1).lines()
                .filter(line -> line.contains("VALIDATION_FAILED"))
                .findFirst()
                .orElseThrow();
        Map<String, Object> error = new ObjectMapper().readValue(feedback, new TypeReference<>() {});
        assertThat(error).containsOnlyKeys("code", "surfaceId", "path", "message");
        assertThat(error).containsEntry("code", "VALIDATION_FAILED");
        assertThat(error).containsEntry("surfaceId", "main");
        assertThat(error).containsEntry("path", "$[1].updateComponents.components[0].component");
        assertThat(error).containsEntry(
                "message",
                "UNKNOWN_COMPONENT_TYPE: component type is not supported by the published catalog");
        assertThat(session.renderedMessages()).hasSize(3);
        assertThat(session.renderedMessages().get(0)).isInstanceOf(A2UiMessage.CreateSurface.class);
        verify(runtimeMetrics).recordDynamicValidationFailed();
        verify(runtimeMetrics).recordDynamicValidationRetrySuccess();
        verify(runtimeMetrics).recordDynamicSurfaceGenerated();
    }

    @Test
    void shouldRetryPlannerOnceAfterDanglingChildIdThenSucceed() {
        AtomicInteger plannerCalls = new AtomicInteger();
        AtomicReference<Map<String, Object>> toolContextRef = new AtomicReference<>();
        when(requestSpec.toolContext(any())).thenAnswer(invocation -> {
            toolContextRef.set(invocation.getArgument(0));
            return requestSpec;
        });
        when(requestSpec.call()).thenAnswer(invocation -> {
            int attempt = plannerCalls.incrementAndGet();
            ToolContext renderContext = new ToolContext(toolContextRef.get());
            if (attempt == 1) {
                dynamicTools.renderA2Ui(
                        "planner-surface",
                        "root",
                        List.of(Map.of(
                                "id", "root",
                                "component", "Button",
                                "child", "submitText",
                                "action", "submit")),
                        null,
                        renderContext);
            } else {
                dynamicTools.renderA2Ui(
                        "planner-surface",
                        "root",
                        List.of(
                                Map.of(
                                        "id", "root",
                                        "component", "Button",
                                        "child", "submitText",
                                        "action", "submit"),
                                Map.of("id", "submitText", "component", "Text", "text", "Submit")),
                        null,
                        renderContext);
            }
            return callResponseSpec;
        });

        DynamicRenderSession session = new DynamicRenderSession(
                "main", A2UiCatalogIds.BASIC_V1, "show a login form", null, A2UiRuntimeEventCollector.DISABLED);
        ToolContext toolContext = new ToolContext(Map.of(A2UiDynamicTools.SESSION_CONTEXT_KEY, session));

        String result = dynamicTools.generateA2Ui(toolContext);

        assertThat(result).isEqualTo("Generated A2UI surface");
        assertThat(plannerCalls.get()).isEqualTo(2);
        assertThat(session.renderedMessages()).hasSize(2);
        verify(runtimeMetrics).recordDynamicValidationFailed();
        verify(runtimeMetrics).recordDynamicValidationRetrySuccess();
        verify(runtimeMetrics).recordDynamicSurfaceGenerated();
    }

    @Test
    void shouldFailFastAfterSecondValidationFailure() {
        AtomicInteger plannerCalls = new AtomicInteger();
        AtomicReference<Map<String, Object>> toolContextRef = new AtomicReference<>();
        when(requestSpec.toolContext(any())).thenAnswer(invocation -> {
            toolContextRef.set(invocation.getArgument(0));
            return requestSpec;
        });
        when(requestSpec.call()).thenAnswer(invocation -> {
            plannerCalls.incrementAndGet();
            ToolContext renderContext = new ToolContext(toolContextRef.get());
            dynamicTools.renderA2Ui(
                    "planner-surface",
                    "root",
                    List.of(Map.of("id", "root", "component", "NotARealComponent")),
                    null,
                    renderContext);
            return callResponseSpec;
        });

        DynamicRenderSession session = new DynamicRenderSession(
                "main", A2UiCatalogIds.BASIC_V1, "show a dashboard", null, A2UiRuntimeEventCollector.DISABLED);
        ToolContext toolContext = new ToolContext(Map.of(A2UiDynamicTools.SESSION_CONTEXT_KEY, session));

        assertThatThrownBy(() -> dynamicTools.generateA2Ui(toolContext))
                .isInstanceOf(SurfaceExecutionException.class)
                .extracting(ex -> ((SurfaceExecutionException) ex).getErrorCode())
                .isEqualTo(SurfaceErrorCodes.A2UI_VALIDATION_FAILED);
        assertThat(plannerCalls.get()).isEqualTo(2);
        verify(runtimeMetrics).recordDynamicValidationFailed();
        verify(runtimeMetrics).recordDynamicValidationRetryFailed();
    }

    @Test
    void shouldEmbedGeneratedCatalogSchemaInRenderToolCallback() {
        ToolCallback callback = dynamicTools.buildRenderA2UiToolCallback(A2UiCatalogIds.BASIC_V1);
        String inputSchema = callback.getToolDefinition().inputSchema();

        assertThat(inputSchema).contains("CheckBox");
        assertThat(inputSchema).contains("\"value\"");
        assertThat(inputSchema).contains("\"label\"");
        assertThat(inputSchema).contains("additionalProperties");
        assertThat(inputSchema).doesNotContain("\"checked\"");
        assertThat(inputSchema)
                .isEqualTo(new A2UiToolSchemaGenerator(A2UiCatalogRegistry.shared())
                        .renderA2UiInputSchema(A2UiCatalogIds.BASIC_V1));
    }

    @Test
    void shouldBuildGenerateA2UiToolCallbackWithoutPlannerTool() {
        ToolCallback callback = dynamicTools.buildGenerateA2UiToolCallback();

        assertThat(callback.getToolDefinition().name()).isEqualTo("generateA2Ui");
        assertThat(callback.getToolDefinition().inputSchema())
                .isEqualTo(A2UiDynamicTools.GENERATE_A2UI_INPUT_SCHEMA);
    }

    @Test
    void shouldReturnDirectFromGenerateAndRenderCallbacks() {
        ToolCallback generate = dynamicTools.buildGenerateA2UiToolCallback();
        ToolCallback render = dynamicTools.buildRenderA2UiToolCallback(A2UiCatalogIds.BASIC_V1);

        assertThat(generate.getToolMetadata().returnDirect()).isTrue();
        assertThat(render.getToolMetadata().returnDirect()).isTrue();
    }
}
