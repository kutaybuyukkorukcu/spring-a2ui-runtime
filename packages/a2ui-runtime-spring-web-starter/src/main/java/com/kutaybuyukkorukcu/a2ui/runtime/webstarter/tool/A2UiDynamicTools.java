package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool;

import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogRegistry;
import com.kutaybuyukkorukcu.a2ui.runtime.error.A2UiDiagnostic;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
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
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.part.MessagePart;
import org.springframework.ai.chat.messages.part.StreamingParts;
import org.springframework.ai.chat.messages.part.ToolCallPart;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.client.advisor.api.Advisor;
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

    public static final String SESSION_CONTEXT_KEY = "a2ui.dynamicRenderSession";
    public static final String GENERATE_TOOL_NAME = "generateA2Ui";
    public static final String RENDER_TOOL_NAME = "renderA2Ui";

    /**
     * One-shot tools. The prompt asks for the call. {@code returnDirect} returns the tool
     * result to the caller instead of feeding it back into another model turn.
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

    public A2UiDynamicTools(
            ChatClient.Builder chatClientBuilder,
            List<Advisor> advisors,
            DynamicA2UiPromptProvider promptProvider,
            A2UiDynamicAssemblyService assemblyService,
            A2UiCatalogRegistry catalogRegistry) {
        this(chatClientBuilder, advisors, promptProvider, assemblyService,
                A2UiRuntimeMetrics.noop(), catalogRegistry);
    }

    public A2UiDynamicTools(
            ChatClient.Builder chatClientBuilder,
            List<Advisor> advisors,
            DynamicA2UiPromptProvider promptProvider,
            A2UiDynamicAssemblyService assemblyService,
            A2UiRuntimeMetrics runtimeMetrics,
            A2UiCatalogRegistry catalogRegistry) {
        this.chatClientBuilder = chatClientBuilder;
        this.advisors = advisors == null ? List.of() : advisors;
        this.promptProvider = promptProvider;
        this.assemblyService = assemblyService;
        this.runtimeMetrics = runtimeMetrics == null ? A2UiRuntimeMetrics.noop() : runtimeMetrics;
        this.toolSchemaGenerator = new A2UiToolSchemaGenerator(catalogRegistry);
    }

    @Tool(description = "Generate a rich A2UI visual surface when a visual UI would help the user.")
    public String generateA2Ui(ToolContext toolContext) {
        DynamicRenderSession session = requireSession(toolContext);
        A2UiRuntimeEventCollector collector = session.eventCollector();
        collector.toolStart(GENERATE_TOOL_NAME);
        try {
            A2UiPromptContext promptContext = promptContext(session);
            PlannerHop hop = session.plannerHop();
            if (hop == null) {
                runPlannerWithOptionalRetry(session, promptContext, null, createPlannerClient());
            } else {
                hop.join();
            }
            if (!session.hasRenderedMessages()) {
                throw new IllegalStateException("Planner did not produce a rendered surface via renderA2Ui");
            }
            runtimeMetrics.recordDynamicSurfaceGenerated();
            return "Generated A2UI surface";
        } finally {
            collector.toolEnd(GENERATE_TOOL_NAME);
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
        collector.toolStart(RENDER_TOOL_NAME);
        try {
            RenderA2UiArgs args = new RenderA2UiArgs(surfaceId, root, components, data);
            List<A2UiMessage> messages = assemblyService.assemble(
                    args, session.catalogId(), session.surfaceId(), session.slot());
            session.setRenderedMessages(messages);
            return "Rendered surface " + session.surfaceId();
        } finally {
            collector.toolEnd(RENDER_TOOL_NAME);
        }
    }

    /**
     * Starts the planner, including its one validation retry, on {@code executor}.
     * The client is built on the caller before the task is submitted.
     */
    public PlannerHop beginPlanner(DynamicRenderSession session, Executor executor) {
        A2UiPromptContext promptContext = promptContext(session);
        ChatClient plannerClient = createPlannerClient();
        PlannerHop hop = new PlannerHop();
        session.attachPlanner(hop);
        FutureTask<Void> task = new FutureTask<>(() -> {
            if (hop.isCancelled() || Thread.currentThread().isInterrupted()) {
                return null;
            }
            try {
                runPlannerWithOptionalRetry(session, promptContext, hop, plannerClient);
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
                List.of(),
                session.slot());
    }

    private void runPlannerWithOptionalRetry(
            DynamicRenderSession session,
            A2UiPromptContext promptContext,
            PlannerHop hop,
            ChatClient plannerClient) {
        if (stopped(hop)) {
            return;
        }
        SurfaceExecutionException validationFailure = null;
        try {
            invokePlanner(session, promptContext, null, plannerClient);
            if (session.hasRenderedMessages()) {
                return;
            }
        } catch (SurfaceExecutionException ex) {
            if (stopped(hop)) {
                return;
            }
            if (session.isSurfaceEnvelopeCommitted()) {
                throw ex;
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
        session.resetProgressiveState();

        List<A2UiDiagnostic> diagnostics = extractDiagnostics(validationFailure);
        try {
            invokePlanner(session, promptContext, diagnostics, plannerClient);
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
            ChatClient plannerClient) {
        Map<String, Object> plannerToolContext = Map.of(SESSION_CONTEXT_KEY, session);
        ToolCallback renderToolCallback = buildRenderA2UiToolCallback(session.catalogId());
        ChatClient.ChatClientRequestSpec requestSpec = plannerClient.prompt()
                .system(promptProvider.createPlannerSystemPrompt(
                        session.catalogId(),
                        session.slot() == null ? null : session.slot().allowedComponentSet()))
                .user(promptProvider.createPlannerUserPrompt(
                        promptContext, session.surfaceId(), validationDiagnostics))
                .toolCallbacks(renderToolCallback)
                .toolContext(plannerToolContext);

        long started = System.nanoTime();
        ObjectMapper objectMapper = new ObjectMapper();
        try {
            ChatClient.StreamResponseSpec streamSpec;
            try {
                streamSpec = requestSpec.stream();
            } catch (RuntimeException ex) {
                if (PlannerStreamFallback.allowed(ex, false, session.isSurfaceEnvelopeCommitted())) {
                    fallbackToCall(session, requestSpec);
                    return;
                }
                throw ex;
            }
            RenderA2UiProgressiveReader reader =
                    new RenderA2UiProgressiveReader(session, assemblyService, objectMapper);
            boolean[] chunkSeen = {false};
            try {
                streamSpec.chatResponse()
                        .doOnNext(response -> {
                            chunkSeen[0] = true;
                            consumePlannerChunk(session, response, reader);
                        })
                        .blockLast();
            } catch (RuntimeException ex) {
                if (PlannerStreamFallback.allowed(ex, chunkSeen[0], session.isSurfaceEnvelopeCommitted())) {
                    fallbackToCall(session, requestSpec);
                    return;
                }
                throw ex;
            }
            if (!session.hasRenderedMessages()) {
                String completeArguments = firstAssembleableArguments(
                        session.takeCompleteRenderToolArguments(),
                        reader.bufferedArguments(),
                        objectMapper);
                if (completeArguments != null) {
                    applyCompleteRenderToolArguments(session, completeArguments, objectMapper);
                }
            }
        } finally {
            runtimeMetrics.recordComposeHop(
                    A2UiComposeHop.PLANNER, Duration.ofNanos(System.nanoTime() - started));
        }
    }

    private static void consumePlannerChunk(
            DynamicRenderSession session, ChatResponse response, RenderA2UiProgressiveReader reader) {
        if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
            return;
        }
        AssistantMessage output = response.getResult().getOutput();
        boolean renderToolSeen = false;
        for (MessagePart part : output.getParts()) {
            if (!(part instanceof ToolCallPart toolCallPart)) {
                continue;
            }
            AssistantMessage.ToolCall toolCall = toolCallPart.toolCall();
            if (toolCall == null || !RENDER_TOOL_NAME.equals(toolCall.name())) {
                continue;
            }
            String arguments = toolCall.arguments();
            if (arguments == null) {
                continue;
            }
            renderToolSeen = true;
            if (StreamingParts.isPartial(toolCallPart)) {
                reader.notePartialDelta();
                reader.appendFragment(arguments);
            } else {
                acceptCompleteRenderArguments(session, reader, arguments);
            }
        }
        if (!renderToolSeen) {
            for (AssistantMessage.ToolCall toolCall : output.getToolCalls()) {
                if (toolCall == null || !RENDER_TOOL_NAME.equals(toolCall.name())) {
                    continue;
                }
                String arguments = toolCall.arguments();
                if (arguments == null || arguments.isBlank()) {
                    continue;
                }
                acceptCompleteRenderArguments(session, reader, arguments);
            }
        }
    }

    private static void fallbackToCall(
            DynamicRenderSession session, ChatClient.ChatClientRequestSpec requestSpec) {
        session.resetProgressiveState();
        requestSpec.call().content();
    }

    private static void acceptCompleteRenderArguments(
            DynamicRenderSession session, RenderA2UiProgressiveReader reader, String arguments) {
        session.setCompleteRenderToolArguments(arguments);
        if (session.sawPartialRenderArgument()) {
            reader.replaceWithComplete(arguments);
        }
    }

    private static String firstAssembleableArguments(
            String completeArguments, String bufferedArguments, ObjectMapper objectMapper) {
        if (assembleable(completeArguments, objectMapper)) {
            return completeArguments;
        }
        if (assembleable(bufferedArguments, objectMapper)) {
            return bufferedArguments;
        }
        return null;
    }

    private static boolean assembleable(String arguments, ObjectMapper objectMapper) {
        if (arguments == null || arguments.isBlank()) {
            return false;
        }
        try {
            Map<String, Object> payload =
                    objectMapper.readValue(arguments, new TypeReference<Map<String, Object>>() {});
            return payload.get("components") instanceof List<?>;
        } catch (Exception ex) {
            return false;
        }
    }

    private void applyCompleteRenderToolArguments(
            DynamicRenderSession session, String arguments, ObjectMapper objectMapper) {
        try {
            Map<String, Object> payload =
                    objectMapper.readValue(arguments, new TypeReference<Map<String, Object>>() {});
            String surfaceId = stringField(payload, "surfaceId");
            String root = stringField(payload, "root");
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> components = (List<Map<String, Object>>) payload.get("components");
            @SuppressWarnings("unchecked")
            Map<String, Object> data = (Map<String, Object>) payload.get("data");
            RenderA2UiArgs args = new RenderA2UiArgs(surfaceId, root, components, data);
            session.setRenderedMessages(assemblyService.assemble(
                    args, session.catalogId(), session.surfaceId(), session.slot()));
        } catch (SurfaceExecutionException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to assemble planner renderA2Ui arguments from stream", ex);
        }
    }

    private static String stringField(Map<String, Object> payload, String key) {
        Object value = payload.get(key);
        return value instanceof String text ? text : null;
    }

    /**
     * Primary-hop callback: exposes only {@code generateA2Ui} (not planner-only {@code renderA2Ui}).
     */
    public ToolCallback buildGenerateA2UiToolCallback() {
        try {
            Method generateMethod = A2UiDynamicTools.class.getDeclaredMethod("generateA2Ui", ToolContext.class);
            ToolDefinition toolDef = ToolDefinition.builder()
                    .name(GENERATE_TOOL_NAME)
                    .description("Generate a rich A2UI visual surface when a visual UI would help the user.")
                    .inputSchema("{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}")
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
                    .name(RENDER_TOOL_NAME)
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
