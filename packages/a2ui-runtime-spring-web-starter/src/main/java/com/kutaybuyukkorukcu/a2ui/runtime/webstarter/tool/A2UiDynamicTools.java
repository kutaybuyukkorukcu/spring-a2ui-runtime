package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool;

import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogRegistry;
import com.kutaybuyukkorukcu.a2ui.runtime.error.A2UiDiagnostic;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.starter.policy.A2UiProviderResolver;
import com.kutaybuyukkorukcu.a2ui.runtime.starter.policy.A2UiProviderType;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceErrorCodes;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceExecutionException;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.prompt.A2UiPromptContext;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.prompt.DynamicA2UiPromptProvider;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiRuntimeEventCollector;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.ChatClientFactories;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiComposeHop;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiRuntimeMetrics;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.surface.A2UiDynamicAssemblyService;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.surface.RenderA2UiArgs;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;
import org.springframework.ai.tool.method.MethodToolCallback;

import java.lang.reflect.Method;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;

/**
 * Spring AI tools for dynamic two-hop compose ({@code generateA2Ui}, {@code renderA2Ui}).
 *
 * @apiNote internal — not a host SPI; remains public until a major version.
 */
public class A2UiDynamicTools {

    static final String GENERATE_A2UI_INPUT_SCHEMA =
            "{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}";

    public static final String SESSION_CONTEXT_KEY = "a2ui.dynamicRenderSession";

    /**
     * Forced {@code tool_choice} plus Spring AI's default tool loop re-sends the same
     * force after a success, so the model cannot stop. {@code returnDirect} executes
     * the tool once and returns to the caller.
     */
    private static final ToolMetadata RETURN_DIRECT = ToolMetadata.builder()
            .returnDirect(true)
            .build();

    private final ChatClient.Builder chatClientBuilder;
    private final List<Advisor> advisors;
    private final DynamicA2UiPromptProvider promptProvider;
    private final A2UiDynamicAssemblyService assemblyService;
    private final A2UiRuntimeMetrics runtimeMetrics;
    private final A2UiToolSchemaGenerator toolSchemaGenerator;
    private final A2UiProviderResolver providerResolver;

    public A2UiDynamicTools(
            ChatClient.Builder chatClientBuilder,
            List<Advisor> advisors,
            DynamicA2UiPromptProvider promptProvider,
            A2UiDynamicAssemblyService assemblyService,
            A2UiCatalogRegistry catalogRegistry) {
        this(chatClientBuilder, advisors, promptProvider, assemblyService,
                A2UiRuntimeMetrics.noop(), catalogRegistry, null);
    }

    public A2UiDynamicTools(
            ChatClient.Builder chatClientBuilder,
            List<Advisor> advisors,
            DynamicA2UiPromptProvider promptProvider,
            A2UiDynamicAssemblyService assemblyService,
            A2UiRuntimeMetrics runtimeMetrics,
            A2UiCatalogRegistry catalogRegistry) {
        this(chatClientBuilder, advisors, promptProvider, assemblyService,
                runtimeMetrics, catalogRegistry, null);
    }

    public A2UiDynamicTools(
            ChatClient.Builder chatClientBuilder,
            List<Advisor> advisors,
            DynamicA2UiPromptProvider promptProvider,
            A2UiDynamicAssemblyService assemblyService,
            A2UiRuntimeMetrics runtimeMetrics,
            A2UiCatalogRegistry catalogRegistry,
            A2UiProviderResolver providerResolver) {
        this.chatClientBuilder = chatClientBuilder;
        this.advisors = advisors == null ? List.of() : advisors;
        this.promptProvider = promptProvider;
        this.assemblyService = assemblyService;
        this.runtimeMetrics = runtimeMetrics == null ? A2UiRuntimeMetrics.noop() : runtimeMetrics;
        this.toolSchemaGenerator = new A2UiToolSchemaGenerator(catalogRegistry);
        this.providerResolver = providerResolver;
    }

    @Tool(description = "Generate a rich A2UI visual surface when a visual UI would help the user.")
    public String generateA2Ui(ToolContext toolContext) {
        DynamicRenderSession session = requireSession(toolContext);
        A2UiRuntimeEventCollector collector = session.eventCollector();
        collector.toolStart(A2UiForcedToolChoiceFactory.GENERATE_TOOL_NAME);
        try {
            A2UiPromptContext promptContext = promptContext(session);
            PlannerHop hop = session.plannerHop();
            if (hop == null) {
                runPlannerWithOptionalRetry(
                        session, promptContext, null, createPlannerClient(), forcedRenderOptions());
            } else {
                hop.join();
            }
            if (!session.hasRenderedMessages()) {
                throw new IllegalStateException("Planner did not produce a rendered surface via renderA2Ui");
            }
            runtimeMetrics.recordDynamicSurfaceGenerated();
            return "Generated A2UI surface";
        } finally {
            collector.toolEnd(A2UiForcedToolChoiceFactory.GENERATE_TOOL_NAME);
        }
    }

    @Tool(description = "Planner-only: emit structured A2UI layout components and optional data model values.")
    public String renderA2Ui(
            @ToolParam(description = "Planner hint for surface id; runtime pins negotiated surface id")
                    String surfaceId,
            @ToolParam(description = "Root component id, typically \"root\"") String root,
            @ToolParam(description = "Flat array of planner-friendly component objects")
                    List<Map<String, Object>> components,
            @ToolParam(description = "Plain JSON data model values", required = false) Map<String, Object> data,
            ToolContext toolContext) {
        DynamicRenderSession session = requireSession(toolContext);
        A2UiRuntimeEventCollector collector = session.eventCollector();
        collector.toolStart(A2UiForcedToolChoiceFactory.RENDER_TOOL_NAME);
        try {
            RenderA2UiArgs args = new RenderA2UiArgs(surfaceId, root, components, data);
            List<A2UiMessage> messages = assemblyService.assemble(args, session.catalogId(), session.surfaceId());
            session.setRenderedMessages(messages);
            return "Rendered surface " + session.surfaceId();
        } finally {
            collector.toolEnd(A2UiForcedToolChoiceFactory.RENDER_TOOL_NAME);
        }
    }

    /**
     * Starts the planner, including its one validation retry, on {@code executor}.
     * The client and the forced options are built on the caller before the task is submitted.
     */
    public PlannerHop beginPlanner(DynamicRenderSession session, Executor executor) {
        A2UiPromptContext promptContext = promptContext(session);
        ChatOptions options = forcedRenderOptions();
        ChatClient plannerClient = createPlannerClient();
        PlannerHop hop = new PlannerHop();
        session.attachPlanner(hop);
        FutureTask<Void> task = new FutureTask<>(() -> {
            if (hop.isCancelled() || Thread.currentThread().isInterrupted()) {
                return null;
            }
            try {
                runPlannerWithOptionalRetry(session, promptContext, hop, plannerClient, options);
            } catch (RuntimeException ex) {
                if (hop.isCancelled()) {
                    return null;
                }
                throw ex;
            }
            return null;
        });
        hop.bind(task);
        session.eventCollector().onCancel(hop::cancel);
        try {
            executor.execute(task);
        } catch (RuntimeException ex) {
            hop.cancel();
            throw ex;
        }
        return hop;
    }

    private static A2UiPromptContext promptContext(DynamicRenderSession session) {
        return new A2UiPromptContext(
                session.userContent(),
                session.contextHints(),
                session.catalogId(),
                List.of());
    }

    private void runPlannerWithOptionalRetry(
            DynamicRenderSession session,
            A2UiPromptContext promptContext,
            PlannerHop hop,
            ChatClient plannerClient,
            ChatOptions options) {
        if (stopped(hop)) {
            return;
        }
        SurfaceExecutionException validationFailure = null;
        try {
            invokePlanner(session, promptContext, null, plannerClient, options);
            if (session.hasRenderedMessages()) {
                return;
            }
        } catch (SurfaceExecutionException ex) {
            if (stopped(hop)) {
                return;
            }
            if (!SurfaceErrorCodes.A2UI_VALIDATION_FAILED.equals(ex.getErrorCode())) {
                throw ex;
            }
            validationFailure = ex;
        }

        if (validationFailure == null) {
            throw new IllegalStateException("Planner did not produce a rendered surface via renderA2Ui");
        }
        if (stopped(hop)) {
            return;
        }

        runtimeMetrics.recordDynamicValidationFailed();
        session.clearRenderedMessages();

        List<A2UiDiagnostic> diagnostics = extractDiagnostics(validationFailure);
        try {
            invokePlanner(session, promptContext, diagnostics, plannerClient, options);
        } catch (SurfaceExecutionException ex) {
            if (SurfaceErrorCodes.A2UI_VALIDATION_FAILED.equals(ex.getErrorCode())) {
                runtimeMetrics.recordDynamicValidationRetryFailed();
            }
            throw ex;
        }

        if (!session.hasRenderedMessages()) {
            runtimeMetrics.recordDynamicValidationRetryFailed();
            throw validationFailure;
        }
        runtimeMetrics.recordDynamicValidationRetrySuccess();
    }

    private static boolean stopped(PlannerHop hop) {
        return hop != null && (hop.isCancelled() || Thread.currentThread().isInterrupted());
    }

    private void invokePlanner(
            DynamicRenderSession session,
            A2UiPromptContext promptContext,
            List<A2UiDiagnostic> validationDiagnostics,
            ChatClient plannerClient,
            ChatOptions options) {
        Map<String, Object> plannerToolContext = Map.of(SESSION_CONTEXT_KEY, session);
        ToolCallback renderToolCallback = buildRenderA2UiToolCallback(session.catalogId());

        long started = System.nanoTime();
        try {
            plannerClient.prompt()
                    .system(promptProvider.createPlannerSystemPrompt(session.catalogId()))
                    .user(promptProvider.createPlannerUserPrompt(
                            promptContext, session.surfaceId(), validationDiagnostics))
                    .toolCallbacks(renderToolCallback)
                    .toolContext(plannerToolContext)
                    .options(options.mutate())
                    .call()
                    .content();
        } finally {
            runtimeMetrics.recordComposeHop(
                    A2UiComposeHop.PLANNER, Duration.ofNanos(System.nanoTime() - started));
        }
    }

    /**
     * Primary-hop callback: exposes only {@code generateA2Ui} (not planner-only {@code renderA2Ui}).
     */
    public ToolCallback buildGenerateA2UiToolCallback() {
        try {
            Method generateMethod = A2UiDynamicTools.class.getDeclaredMethod("generateA2Ui", ToolContext.class);
            ToolDefinition toolDef = ToolDefinition.builder()
                    .name(A2UiForcedToolChoiceFactory.generateToolName())
                    .description("Generate a rich A2UI visual surface when a visual UI would help the user.")
                    .inputSchema(GENERATE_A2UI_INPUT_SCHEMA)
                    .build();

            return MethodToolCallback.builder()
                    .toolDefinition(toolDef)
                    .toolMetadata(RETURN_DIRECT)
                    .toolMethod(generateMethod)
                    .toolObject(this)
                    .build();
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException("generateA2Ui method not found on A2UiDynamicTools", e);
        }
    }

    ToolCallback buildRenderA2UiToolCallback(String catalogId) {
        try {
            Method renderMethod = A2UiDynamicTools.class.getDeclaredMethod(
                    "renderA2Ui", String.class, String.class, List.class, Map.class, ToolContext.class);

            String inputSchema = toolSchemaGenerator.renderA2UiInputSchema(catalogId);
            ToolDefinition toolDef = ToolDefinition.builder()
                    .name(A2UiForcedToolChoiceFactory.renderToolName())
                    .description("Planner-only: emit structured A2UI layout components and optional data model values.")
                    .inputSchema(inputSchema)
                    .build();

            return MethodToolCallback.builder()
                    .toolDefinition(toolDef)
                    .toolMetadata(RETURN_DIRECT)
                    .toolMethod(renderMethod)
                    .toolObject(this)
                    .build();
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException("renderA2Ui method not found on A2UiDynamicTools", e);
        }
    }

    private ChatClient createPlannerClient() {
        return ChatClientFactories.cloneWithAdvisors(chatClientBuilder, advisors);
    }

    private ChatOptions forcedRenderOptions() {
        A2UiProviderType provider = providerResolver == null
                ? A2UiProviderType.UNKNOWN
                : providerResolver.resolve(null);
        return A2UiForcedToolChoiceFactory.forcedRenderA2UiToolChoice(provider);
    }

    private DynamicRenderSession requireSession(ToolContext toolContext) {
        if (toolContext == null || toolContext.getContext() == null) {
            throw new IllegalStateException("Dynamic render session is not available in ToolContext");
        }
        Object session = toolContext.getContext().get(SESSION_CONTEXT_KEY);
        if (!(session instanceof DynamicRenderSession renderSession)) {
            throw new IllegalStateException("Dynamic render session is not bound in ToolContext");
        }
        return renderSession;
    }

    private static List<A2UiDiagnostic> extractDiagnostics(SurfaceExecutionException ex) {
        Object details = ex.getDetails();
        if (!(details instanceof List<?> diagnostics) || diagnostics.isEmpty()) {
            return List.of();
        }
        List<A2UiDiagnostic> typed = new ArrayList<>(diagnostics.size());
        for (Object item : diagnostics) {
            if (item instanceof A2UiDiagnostic diagnostic) {
                typed.add(diagnostic);
            }
        }
        return typed;
    }
}
