package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool;

import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogRegistry;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.validation.A2UiMessageValidator;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceErrorCodes;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceExecutionException;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.prompt.DynamicA2UiPromptProvider;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiRuntimeEventCollector;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiRuntimeMetrics;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.surface.A2UiDynamicAssemblyService;
import com.kutaybuyukkorukcu.a2ui.runtime.surface.A2UiDynamicComponentNormalizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.part.StreamingParts;
import org.springframework.ai.chat.messages.part.ToolCallPart;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.model.ToolContext;
import reactor.core.publisher.Flux;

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
import static org.mockito.Mockito.when;

class A2UiProgressiveRenderStreamTest {

    private static final String FULL_ARGS = "{\"surfaceId\":\"main\",\"root\":\"root\",\"components\":["
            + "{\"id\":\"root\",\"component\":\"Column\",\"children\":[\"title\"],\"justify\":\"start\"},"
            + "{\"id\":\"title\",\"component\":\"Text\",\"text\":\"Hello\",\"variant\":\"body\"}"
            + "],\"data\":{\"heading\":\"Hello\"}}";

    private ChatClient.Builder builder;
    private ChatClient chatClient;
    private ChatClient.ChatClientRequestSpec requestSpec;
    private ChatClient.StreamResponseSpec streamResponseSpec;
    private A2UiDynamicTools dynamicTools;

    @BeforeEach
    void setUp() {
        builder = mock(ChatClient.Builder.class);
        chatClient = mock(ChatClient.class);
        requestSpec = mock(ChatClient.ChatClientRequestSpec.class);
        streamResponseSpec = mock(ChatClient.StreamResponseSpec.class);

        A2UiDynamicAssemblyService assemblyService = new A2UiDynamicAssemblyService(
                new A2UiDynamicComponentNormalizer(),
                new A2UiMessageValidator());
        dynamicTools = new A2UiDynamicTools(
                builder,
                List.of(),
                new DynamicA2UiPromptProvider(),
                assemblyService,
                mock(A2UiRuntimeMetrics.class),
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
        when(requestSpec.toolContext(any())).thenReturn(requestSpec);
        when(requestSpec.stream()).thenReturn(streamResponseSpec);
    }

    @Test
    void openAiStyleDeltasEmitComponentsBeforeRenderToolRuns() {
        AtomicReference<Map<String, Object>> toolContextRef = new AtomicReference<>();
        List<A2UiMessage> streamed = new ArrayList<>();
        when(requestSpec.toolContext(any())).thenAnswer(invocation -> {
            toolContextRef.set(invocation.getArgument(0));
            return requestSpec;
        });

        String part1 = FULL_ARGS.substring(0, 60);
        String part2 = FULL_ARGS.substring(60, 120);
        when(streamResponseSpec.chatResponse()).thenReturn(Flux.concat(
                Flux.just(chunk(part1, true, 0), chunk(part2, true, 0), chunk(FULL_ARGS, false, 0)),
                Flux.defer(() -> {
                    ToolContext ctx = new ToolContext(toolContextRef.get());
                    dynamicTools.renderA2Ui("main", "root", List.of(
                            Map.of("id", "root", "component", "Column", "children", List.of("title"), "justify", "start"),
                            Map.of("id", "title", "component", "Text", "text", "Hello", "variant", "body")),
                            Map.of("heading", "Hello"), ctx);
                    return Flux.empty();
                })));

        DynamicRenderSession session = new DynamicRenderSession(
                "main", A2UiCatalogIds.BASIC_V1, "show dashboard", null, collector(streamed));
        dynamicTools.beginPlanner(session, Runnable::run).join();

        assertThat(streamed.get(0)).isInstanceOf(A2UiMessage.CreateSurface.class);
        assertThat(streamed.stream().filter(A2UiMessage.UpdateComponents.class::isInstance)).hasSize(2);
        assertThat(session.messagesForPostGenerateEmit()).hasSize(1);
        assertThat(session.messagesForPostGenerateEmit().getFirst()).isInstanceOf(A2UiMessage.UpdateDataModel.class);
    }

    @Test
    void googleStyleCompletePartDefersSurfaceEnvelopesUntilRenderTool() {
        AtomicReference<Map<String, Object>> toolContextRef = new AtomicReference<>();
        List<A2UiMessage> streamed = new ArrayList<>();
        when(requestSpec.toolContext(any())).thenAnswer(invocation -> {
            toolContextRef.set(invocation.getArgument(0));
            return requestSpec;
        });
        when(streamResponseSpec.chatResponse()).thenReturn(Flux.concat(
                Flux.just(chunk(FULL_ARGS, false, 0)),
                Flux.defer(() -> {
                    ToolContext ctx = new ToolContext(toolContextRef.get());
                    dynamicTools.renderA2Ui("main", "root", List.of(
                            Map.of("id", "root", "component", "Column", "children", List.of("title"), "justify", "start"),
                            Map.of("id", "title", "component", "Text", "text", "Hello", "variant", "body")),
                            Map.of("heading", "Hello"), ctx);
                    return Flux.empty();
                })));

        DynamicRenderSession session = new DynamicRenderSession(
                "main", A2UiCatalogIds.BASIC_V1, "show dashboard", null, collector(streamed));
        dynamicTools.beginPlanner(session, Runnable::run).join();

        assertThat(streamed).isEmpty();
        assertThat(session.renderedMessages()).hasSize(3);
    }

    @Test
    void firstComponentInvalidRetriesInvisiblyBeforeCommit() {
        AtomicInteger plannerRuns = new AtomicInteger();
        AtomicReference<Map<String, Object>> toolContextRef = new AtomicReference<>();
        when(requestSpec.toolContext(any())).thenAnswer(invocation -> {
            toolContextRef.set(invocation.getArgument(0));
            return requestSpec;
        });

        when(streamResponseSpec.chatResponse()).thenAnswer(invocation -> {
            int run = plannerRuns.incrementAndGet();
            if (run == 1) {
                String bad = "{\"components\":[{\"id\":\"root\",\"component\":\"NotARealComponent\"}]}";
                return Flux.concat(
                        Flux.just(chunk(bad.substring(0, 30), true, 0), chunk(bad.substring(30), false, 0)),
                        Flux.defer(() -> {
                            ToolContext ctx = new ToolContext(toolContextRef.get());
                            dynamicTools.renderA2Ui(
                                    "main", "root", List.of(Map.of("id", "root", "component", "NotARealComponent")), null, ctx);
                            return Flux.empty();
                        }));
            }
            return Flux.concat(
                    Flux.just(chunk(FULL_ARGS, false, 0)),
                    Flux.defer(() -> {
                        ToolContext ctx = new ToolContext(toolContextRef.get());
                        dynamicTools.renderA2Ui("main", "root", List.of(
                                Map.of("id", "root", "component", "Column", "children", List.of("title"), "justify", "start"),
                                Map.of("id", "title", "component", "Text", "text", "Hello", "variant", "body")),
                                Map.of("heading", "Hello"), ctx);
                        return Flux.empty();
                    }));
        });

        DynamicRenderSession session = new DynamicRenderSession(
                "main", A2UiCatalogIds.BASIC_V1, "show dashboard", null, A2UiRuntimeEventCollector.DISABLED);
        PlannerHop hop = dynamicTools.beginPlanner(session, Runnable::run);
        hop.join();
        assertThat(plannerRuns.get()).isEqualTo(2);
        assertThat(session.hasRenderedMessages()).isTrue();
    }

    @Test
    void failureAfterFirstEmitDoesNotRetry() {
        AtomicInteger plannerRuns = new AtomicInteger();
        AtomicReference<Map<String, Object>> toolContextRef = new AtomicReference<>();
        List<A2UiMessage> streamed = new ArrayList<>();
        when(requestSpec.toolContext(any())).thenAnswer(invocation -> {
            toolContextRef.set(invocation.getArgument(0));
            return requestSpec;
        });

        String rootOnly = "{\"components\":[{\"id\":\"root\",\"component\":\"Column\",\"children\":[\"title\"]}]}";
        String rootAndBadTitle = "{\"components\":["
                + "{\"id\":\"root\",\"component\":\"Column\",\"children\":[\"title\"]},"
                + "{\"id\":\"title\",\"component\":\"NotARealComponent\"}"
                + "]}";
        when(streamResponseSpec.chatResponse()).thenAnswer(invocation -> {
            plannerRuns.incrementAndGet();
            return Flux.concat(
                    Flux.just(
                            chunk("{\"components\":[{\"id\":\"root\"", true, 0),
                            chunk("\",\"component\":\"Column\",\"children\":[\"title\"]}]}", false, 0),
                            chunk(rootAndBadTitle, false, 0)),
                    Flux.defer(() -> {
                        ToolContext ctx = new ToolContext(toolContextRef.get());
                        dynamicTools.renderA2Ui(
                                "main",
                                "root",
                                List.of(
                                        Map.of("id", "root", "component", "Column", "children", List.of("title")),
                                        Map.of("id", "title", "component", "NotARealComponent")),
                                null,
                                ctx);
                        return Flux.empty();
                    }));
        });

        DynamicRenderSession session = new DynamicRenderSession(
                "main", A2UiCatalogIds.BASIC_V1, "show dashboard", null, collector(streamed));
        PlannerHop hop = dynamicTools.beginPlanner(session, Runnable::run);

        assertThatThrownBy(hop::join)
                .isInstanceOf(SurfaceExecutionException.class)
                .extracting(ex -> ((SurfaceExecutionException) ex).getErrorCode())
                .isEqualTo(SurfaceErrorCodes.A2UI_VALIDATION_FAILED);
        assertThat(plannerRuns.get()).isEqualTo(1);
        assertThat(streamed).hasSize(2);
        assertThat(streamed.get(0)).isInstanceOf(A2UiMessage.CreateSurface.class);
        assertThat(streamed.get(1)).isInstanceOf(A2UiMessage.UpdateComponents.class);
    }

    @Test
    void completeStreamWithoutToolCallbackAssemblesOnce() {
        when(streamResponseSpec.chatResponse()).thenReturn(Flux.just(chunk(FULL_ARGS, false, 0)));

        DynamicRenderSession session = new DynamicRenderSession(
                "main", A2UiCatalogIds.BASIC_V1, "show dashboard", null, A2UiRuntimeEventCollector.DISABLED);
        dynamicTools.beginPlanner(session, Runnable::run).join();

        assertThat(session.renderedMessages()).hasSize(3);
    }

    @Test
    void deltaStreamWithoutToolCallbackAssemblesOnce() {
        String part1 = FULL_ARGS.substring(0, FULL_ARGS.indexOf("},{\"id\":\"title\"") + 1);
        String part2 = FULL_ARGS.substring(part1.length());
        when(streamResponseSpec.chatResponse()).thenReturn(Flux.just(
                chunk(part1, true, 0),
                chunk(part2, true, 0)));

        List<A2UiMessage> streamed = new ArrayList<>();
        DynamicRenderSession session = new DynamicRenderSession(
                "main", A2UiCatalogIds.BASIC_V1, "show dashboard", null, collector(streamed));
        dynamicTools.beginPlanner(session, Runnable::run).join();

        assertThat(streamed).anyMatch(A2UiMessage.CreateSurface.class::isInstance);
        assertThat(streamed).anyMatch(A2UiMessage.UpdateComponents.class::isInstance);
        assertThat(session.renderedMessages()).hasSize(3);
        assertThat(session.messagesForPostGenerateEmit())
                .singleElement()
                .isInstanceOf(A2UiMessage.UpdateDataModel.class);
    }

    @Test
    void midStreamUnsupportedOperationAfterFirstEmitDoesNotCallAgain() {
        AtomicInteger plannerCalls = new AtomicInteger();
        ChatClient.CallResponseSpec callResponseSpec = mock(ChatClient.CallResponseSpec.class);
        when(callResponseSpec.content()).thenReturn("ok");
        when(requestSpec.call()).thenAnswer(invocation -> {
            plannerCalls.incrementAndGet();
            return callResponseSpec;
        });
        String rootClosed =
                "{\"components\":[{\"id\":\"root\",\"component\":\"Column\",\"children\":[\"title\"]}]}";
        when(streamResponseSpec.chatResponse()).thenReturn(Flux.concat(
                Flux.just(chunk(rootClosed, true, 0)),
                Flux.error(new UnsupportedOperationException("provider failed mid stream"))));

        List<A2UiMessage> streamed = new ArrayList<>();
        DynamicRenderSession session = new DynamicRenderSession(
                "main", A2UiCatalogIds.BASIC_V1, "show dashboard", null, collector(streamed));

        assertThatThrownBy(() -> dynamicTools.beginPlanner(session, Runnable::run).join())
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("provider failed mid stream");
        assertThat(plannerCalls).hasValue(0);
        assertThat(streamed).anyMatch(A2UiMessage.CreateSurface.class::isInstance);
        assertThat(streamed).anyMatch(A2UiMessage.UpdateComponents.class::isInstance);
    }

    @Test
    void midStreamUnsupportedOperationBeforeEmitDoesNotCallAgain() {
        AtomicInteger plannerCalls = new AtomicInteger();
        AtomicReference<Map<String, Object>> toolContextRef = new AtomicReference<>();
        when(requestSpec.toolContext(any())).thenAnswer(invocation -> {
            toolContextRef.set(invocation.getArgument(0));
            return requestSpec;
        });
        ChatClient.CallResponseSpec callResponseSpec = mock(ChatClient.CallResponseSpec.class);
        when(callResponseSpec.content()).thenReturn("ok");
        when(requestSpec.call()).thenAnswer(invocation -> {
            plannerCalls.incrementAndGet();
            ToolContext ctx = new ToolContext(toolContextRef.get());
            dynamicTools.renderA2Ui(
                    "main",
                    "root",
                    List.of(
                            Map.of("id", "root", "component", "Column", "children", List.of("title"), "justify", "start"),
                            Map.of("id", "title", "component", "Text", "text", "Hello", "variant", "body")),
                    Map.of("heading", "Hello"),
                    ctx);
            return callResponseSpec;
        });
        when(streamResponseSpec.chatResponse()).thenReturn(Flux.concat(
                Flux.just(chunk("{\"components\":[", true, 0)),
                Flux.error(new UnsupportedOperationException("provider failed mid stream"))));

        DynamicRenderSession session = new DynamicRenderSession(
                "main", A2UiCatalogIds.BASIC_V1, "show dashboard", null, A2UiRuntimeEventCollector.DISABLED);

        assertThatThrownBy(() -> dynamicTools.beginPlanner(session, Runnable::run).join())
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("provider failed mid stream");
        assertThat(plannerCalls).hasValue(0);
        assertThat(session.isSurfaceEnvelopeCommitted()).isFalse();
    }

    @Test
    void streamingUnsupportedBeforeEmitResetsDeltaPathAndReturnsTheFullSurface() {
        AtomicReference<Map<String, Object>> toolContextRef = new AtomicReference<>();
        when(requestSpec.toolContext(any())).thenAnswer(invocation -> {
            toolContextRef.set(invocation.getArgument(0));
            return requestSpec;
        });
        when(requestSpec.stream()).thenThrow(new UnsupportedOperationException("streaming is not supported"));
        ChatClient.CallResponseSpec callResponseSpec = mock(ChatClient.CallResponseSpec.class);
        when(callResponseSpec.content()).thenReturn("ok");
        when(requestSpec.call()).thenAnswer(invocation -> {
            ToolContext ctx = new ToolContext(toolContextRef.get());
            dynamicTools.renderA2Ui(
                    "main",
                    "root",
                    List.of(
                            Map.of("id", "root", "component", "Column", "children", List.of("title"), "justify", "start"),
                            Map.of("id", "title", "component", "Text", "text", "Hello", "variant", "body")),
                    Map.of("heading", "Hello"),
                    ctx);
            return callResponseSpec;
        });

        DynamicRenderSession session = new DynamicRenderSession(
                "main", A2UiCatalogIds.BASIC_V1, "show dashboard", null, A2UiRuntimeEventCollector.DISABLED);
        session.markDeltaPath();
        dynamicTools.beginPlanner(session, Runnable::run).join();

        assertThat(session.sawPartialRenderArgument()).isFalse();
        assertThat(session.messagesForPostGenerateEmit()).anyMatch(A2UiMessage.CreateSurface.class::isInstance);
        assertThat(session.messagesForPostGenerateEmit()).anyMatch(A2UiMessage.UpdateComponents.class::isInstance);
        assertThat(session.messagesForPostGenerateEmit()).anyMatch(A2UiMessage.UpdateDataModel.class::isInstance);
    }

    @Test
    void fluxThatRefusesStreamingBeforeAnyChunkFallsBackToCall() {
        AtomicReference<Map<String, Object>> toolContextRef = new AtomicReference<>();
        when(requestSpec.toolContext(any())).thenAnswer(invocation -> {
            toolContextRef.set(invocation.getArgument(0));
            return requestSpec;
        });
        when(streamResponseSpec.chatResponse()).thenReturn(
                Flux.error(new UnsupportedOperationException("streaming is not supported")));
        ChatClient.CallResponseSpec callResponseSpec = mock(ChatClient.CallResponseSpec.class);
        when(callResponseSpec.content()).thenReturn("ok");
        when(requestSpec.call()).thenAnswer(invocation -> {
            ToolContext ctx = new ToolContext(toolContextRef.get());
            dynamicTools.renderA2Ui(
                    "main",
                    "root",
                    List.of(
                            Map.of("id", "root", "component", "Column", "children", List.of("title"), "justify", "start"),
                            Map.of("id", "title", "component", "Text", "text", "Hello", "variant", "body")),
                    null,
                    ctx);
            return callResponseSpec;
        });

        DynamicRenderSession session = new DynamicRenderSession(
                "main", A2UiCatalogIds.BASIC_V1, "show dashboard", null, A2UiRuntimeEventCollector.DISABLED);
        dynamicTools.beginPlanner(session, Runnable::run).join();

        assertThat(session.messagesForPostGenerateEmit()).anyMatch(A2UiMessage.CreateSurface.class::isInstance);
        assertThat(session.messagesForPostGenerateEmit()).anyMatch(A2UiMessage.UpdateComponents.class::isInstance);
        assertThat(session.messagesForPostGenerateEmit()).noneMatch(A2UiMessage.UpdateDataModel.class::isInstance);
    }

    @Test
    void partialChunkHasNoAggregateToolCalls() {
        ChatResponse partial = chunk("{\"components\":[", true, 0);
        AssistantMessage assistant = partial.getResult().getOutput();
        assertThat(assistant.getToolCalls()).isEmpty();
        assertThat(assistant.hasToolCalls()).isFalse();
    }

    private static A2UiRuntimeEventCollector collector(List<A2UiMessage> sink) {
        A2UiRuntimeEventCollector collector = new A2UiRuntimeEventCollector("run-1", false);
        collector.sendLive(event -> {
            if (event instanceof com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiRuntimeEvent.Surface surface) {
                sink.add(surface.message());
            }
        });
        return collector;
    }

    private static ChatResponse chunk(String arguments, boolean partial, int index) {
        AssistantMessage.ToolCall toolCall = new AssistantMessage.ToolCall(
                "call-1", "function", A2UiDynamicTools.RENDER_TOOL_NAME, arguments);
        ToolCallPart part = ToolCallPart.of(toolCall);
        part = partial
                ? (ToolCallPart) StreamingParts.partial(part, index)
                : (ToolCallPart) StreamingParts.complete(part, index);
        AssistantMessage assistant = AssistantMessage.builder()
                .content("")
                .parts(List.of(part))
                .build();
        return new ChatResponse(List.of(new Generation(assistant)));
    }
}