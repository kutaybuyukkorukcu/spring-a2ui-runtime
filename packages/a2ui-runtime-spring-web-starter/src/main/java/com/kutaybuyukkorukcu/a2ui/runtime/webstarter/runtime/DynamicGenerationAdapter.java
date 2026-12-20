package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime;

import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.prompt.A2UiPromptContext;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.prompt.DynamicA2UiPromptProvider;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiComposeHop;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiRuntimeMetrics;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool.A2UiDynamicTools;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool.DynamicRenderSession;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool.PlannerHop;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.tool.ToolCallback;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * Dynamic two-hop generation. The planner starts when {@code generate} starts and the primary
 * hop joins it from {@code generateA2Ui}. The prompts ask for those tools. Catalog validation
 * retries once. A hop that is not joined is cancelled.
 *
 * @apiNote internal — not a host SPI; remains public until a major version.
 */
public final class DynamicGenerationAdapter implements GenerationModeAdapter {

    public static final String DEFAULT_SURFACE_ID = "main";
    public static final String GENERATE_TOOL_NAME = A2UiDynamicTools.GENERATE_TOOL_NAME;

    private final DynamicA2UiPromptProvider promptProvider;
    private final A2UiDynamicTools dynamicTools;
    private final A2UiRuntimeMetrics runtimeMetrics;
    private final Executor plannerExecutor;

    public DynamicGenerationAdapter(
            DynamicA2UiPromptProvider promptProvider,
            A2UiDynamicTools dynamicTools) {
        this(promptProvider, dynamicTools, A2UiRuntimeMetrics.noop());
    }

    public DynamicGenerationAdapter(
            DynamicA2UiPromptProvider promptProvider,
            A2UiDynamicTools dynamicTools,
            A2UiRuntimeMetrics runtimeMetrics) {
        this(promptProvider, dynamicTools, runtimeMetrics, A2UiComposeExecutor.inline());
    }

    public DynamicGenerationAdapter(
            DynamicA2UiPromptProvider promptProvider,
            A2UiDynamicTools dynamicTools,
            A2UiRuntimeMetrics runtimeMetrics,
            Executor plannerExecutor) {
        this.promptProvider = promptProvider;
        this.dynamicTools = dynamicTools;
        this.runtimeMetrics = runtimeMetrics == null ? A2UiRuntimeMetrics.noop() : runtimeMetrics;
        this.plannerExecutor = plannerExecutor == null ? A2UiComposeExecutor.inline() : plannerExecutor;
    }

    static long primaryOwnNanos(long elapsedNanos, long joinWaitNanos) {
        long wait = Math.max(0L, joinWaitNanos);
        return Math.max(0L, elapsedNanos - wait);
    }

    @Override
    public GeneratedSurface generate(
            ChatClient chatClient,
            A2UiPromptContext promptContext,
            A2UiRuntimeEventCollector collector) {
        DynamicRenderSession session = new DynamicRenderSession(
                DEFAULT_SURFACE_ID,
                promptContext.catalogId(),
                promptContext.content(),
                promptContext.contextHints(),
                collector,
                promptContext.slot());
        ToolCallback generateToolCallback = dynamicTools.buildGenerateA2UiToolCallback();
        PlannerHop hop = null;
        try {
            hop = dynamicTools.beginPlanner(session, plannerExecutor);
            String assistantContent;
            long started = System.nanoTime();
            try {
                assistantContent = chatClient.prompt()
                        .system(promptProvider.createPrimarySystemPrompt())
                        .user(promptProvider.createPrimaryUserPrompt(promptContext))
                        .toolCallbacks(generateToolCallback)
                        .toolContext(Map.of(A2UiDynamicTools.SESSION_CONTEXT_KEY, session))
                        .call()
                        .content();
            } finally {
                runtimeMetrics.recordComposeHop(
                        A2UiComposeHop.PRIMARY,
                        Duration.ofNanos(primaryOwnNanos(System.nanoTime() - started, hop.joinWaitNanos())));
            }
            collector.assistantText(assistantContent);
            if (hop.joined() && session.hasRenderedMessages()) {
                List<A2UiMessage> pending = session.messagesForPostGenerateEmit();
                if (session.isSurfaceEnvelopeCommitted()) {
                    return GeneratedSurface.alreadyEmitted(pending);
                }
                return GeneratedSurface.pending(pending);
            }
            return GeneratedSurface.pending(List.of());
        } finally {
            if (hop != null && !hop.joined()) {
                hop.cancel();
            }
        }
    }

    @Override
    public String missingSurfaceMessage() {
        return "Dynamic orchestration did not produce a rendered surface";
    }
}
