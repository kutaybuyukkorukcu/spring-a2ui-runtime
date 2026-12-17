package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime;

import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogRegistry;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.surface.A2UiDynamicComponentNormalizer;
import com.kutaybuyukkorukcu.a2ui.runtime.surface.A2UiSurfaceBuffer;
import com.kutaybuyukkorukcu.a2ui.runtime.validation.A2UiMessageValidator;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.prompt.DynamicA2UiPromptProvider;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiRuntimeMetrics;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.surface.A2UiDynamicAssemblyService;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.surface.RenderA2UiArgumentCursor;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool.A2UiDynamicTools;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool.DynamicRenderSession;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool.PlannerHop;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.part.StreamingParts;
import org.springframework.ai.chat.messages.part.ToolCallPart;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.model.ToolContext;
import reactor.core.publisher.Flux;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * ADR 007 guardrails: progressive render state stays on {@link DynamicRenderSession},
 * not on the compose pool or shared services.
 */
class A2UiProgressiveRenderingGuardrailTest {

    private static final Set<Class<?>> FORBIDDEN_FIELD_TYPES = Set.of(
            RenderA2UiArgumentCursor.class,
            DynamicRenderSession.class,
            A2UiSurfaceBuffer.class);

    @Test
    void composeServicesDoNotHoldProgressiveRenderStateFields() {
        Stream.of(A2UiComposeExecutor.class, A2UiDynamicTools.class, A2UiDynamicAssemblyService.class)
                .forEach(type -> {
                    for (Field field : type.getDeclaredFields()) {
                        assertThat(FORBIDDEN_FIELD_TYPES)
                                .as("%s must not declare field %s of progressive render state type", type.getName(), field.getName())
                                .doesNotContain(field.getType());
                    }
                });
    }

    @Test
    void twoPlannerSessionsOnOneExecutorStayIsolated() {
        A2UiComposeExecutor executor = new A2UiComposeExecutor(2);
        try {
            SessionHarness alpha = sessionHarness("Alpha text");
            SessionHarness beta = sessionHarness("Beta text");

            PlannerHop alphaHop = alpha.tools().beginPlanner(alpha.session(), executor);
            PlannerHop betaHop = beta.tools().beginPlanner(beta.session(), executor);

            alphaHop.join();
            betaHop.join();

            assertThat(surfaceText(alpha.session())).isEqualTo("Alpha text");
            assertThat(surfaceText(beta.session())).isEqualTo("Beta text");
        } finally {
            executor.close();
        }
    }

    private static String surfaceText(DynamicRenderSession session) {
        return session.renderedMessages().stream()
                .filter(A2UiMessage.UpdateComponents.class::isInstance)
                .map(A2UiMessage.UpdateComponents.class::cast)
                .flatMap(update -> update.components().stream())
                .filter(component -> "title".equals(component.id()))
                .map(component -> component.properties().get("text"))
                .filter(String.class::isInstance)
                .map(String.class::cast)
                .findFirst()
                .orElseThrow();
    }

    private static SessionHarness sessionHarness(String titleText) {
        ChatClient.Builder builder = mock(ChatClient.Builder.class);
        ChatClient chatClient = mock(ChatClient.class);
        ChatClient.ChatClientRequestSpec requestSpec = mock(ChatClient.ChatClientRequestSpec.class);
        ChatClient.StreamResponseSpec streamResponseSpec = mock(ChatClient.StreamResponseSpec.class);
        AtomicReference<Map<String, Object>> toolContextRef = new AtomicReference<>();

        A2UiDynamicAssemblyService assemblyService = new A2UiDynamicAssemblyService(
                new A2UiDynamicComponentNormalizer(),
                new A2UiMessageValidator());
        A2UiDynamicTools tools = new A2UiDynamicTools(
                builder,
                List.of(),
                new DynamicA2UiPromptProvider(),
                assemblyService,
                A2UiRuntimeMetrics.noop(),
                A2UiCatalogRegistry.shared());

        when(builder.clone()).thenReturn(builder);
        when(builder.defaultAdvisors(any(org.springframework.ai.chat.client.advisor.api.Advisor.class)))
                .thenReturn(builder);
        when(builder.build()).thenReturn(chatClient);
        when(chatClient.prompt()).thenReturn(requestSpec);
        when(requestSpec.system(anyString())).thenReturn(requestSpec);
        when(requestSpec.user(anyString())).thenReturn(requestSpec);
        when(requestSpec.toolCallbacks(any(org.springframework.ai.tool.ToolCallback.class))).thenReturn(requestSpec);
        when(requestSpec.toolCallbacks(any(org.springframework.ai.tool.ToolCallback[].class))).thenReturn(requestSpec);
        when(requestSpec.toolContext(any())).thenAnswer(invocation -> {
            toolContextRef.set(invocation.getArgument(0));
            return requestSpec;
        });
        when(requestSpec.stream()).thenReturn(streamResponseSpec);

        String args = "{\"surfaceId\":\"main\",\"root\":\"root\",\"components\":["
                + "{\"id\":\"root\",\"component\":\"Column\",\"children\":[\"title\"],\"justify\":\"start\"},"
                + "{\"id\":\"title\",\"component\":\"Text\",\"text\":\"" + titleText + "\",\"variant\":\"body\"}"
                + "]}";

        when(streamResponseSpec.chatResponse()).thenReturn(Flux.concat(
                Flux.just(completeChunk(args)),
                Flux.defer(() -> {
                    ToolContext ctx = new ToolContext(toolContextRef.get());
                    tools.renderA2Ui(
                            "main",
                            "root",
                            List.of(
                                    Map.of("id", "root", "component", "Column", "children", List.of("title"), "justify", "start"),
                                    Map.of("id", "title", "component", "Text", "text", titleText, "variant", "body")),
                            null,
                            ctx);
                    return Flux.empty();
                })));

        DynamicRenderSession session = new DynamicRenderSession(
                "main", A2UiCatalogIds.BASIC_V1, "request for " + titleText, null, A2UiRuntimeEventCollector.DISABLED);
        return new SessionHarness(tools, session);
    }

    private static ChatResponse completeChunk(String arguments) {
        AssistantMessage.ToolCall toolCall = new AssistantMessage.ToolCall(
                "call-1", "function", A2UiDynamicTools.RENDER_TOOL_NAME, arguments);
        ToolCallPart part = (ToolCallPart) StreamingParts.complete(ToolCallPart.of(toolCall), 0);
        AssistantMessage assistant = AssistantMessage.builder()
                .content("")
                .parts(List.of(part))
                .build();
        return new ChatResponse(List.of(new Generation(assistant)));
    }

    private record SessionHarness(A2UiDynamicTools tools, DynamicRenderSession session) {
    }
}