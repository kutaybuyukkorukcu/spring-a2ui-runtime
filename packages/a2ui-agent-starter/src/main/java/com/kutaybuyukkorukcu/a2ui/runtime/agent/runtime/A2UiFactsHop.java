package com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime;

import com.kutaybuyukkorukcu.a2ui.runtime.error.A2UiErrorCode;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceExecutionException;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiRuntimeEvent;
import io.micrometer.observation.ObservationRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.model.tool.ToolCallConfirmationPolicy;
import org.springframework.ai.model.tool.ToolExecutionEligibilityChecker;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.execution.ToolExecutionExceptionProcessor;
import org.springframework.ai.tool.metadata.ToolMetadata;
import org.springframework.core.env.Environment;
import org.springframework.core.env.StandardEnvironment;

/**
 * One ChatClient hop that may call host tools, then writes the gathered facts onto
 * the surface request context the compose path already reads.
 */
public final class A2UiFactsHop {

    static final String FACTS_HEADER = "World facts:";

    public static final String FACTS_HOP_ADVISOR = "a2UiFactsHopAdvisor";

    private final ChatModel chatModel;
    private final A2UiHostToolCatalog toolCatalog;
    private final int maxToolRounds;
    private final List<Advisor> factsHopAdvisors;
    private final ObservationRegistry observationRegistry;
    private final Environment environment;
    private final List<ToolCallConfirmationPolicy> confirmationPolicies;
    private final ToolExecutionEligibilityChecker eligibilityChecker;
    private final ToolExecutionExceptionProcessor exceptionProcessor;

    public A2UiFactsHop(ChatModel chatModel, A2UiHostToolCatalog toolCatalog, int maxToolRounds) {
        this(
                chatModel,
                toolCatalog,
                maxToolRounds,
                List.of(),
                ObservationRegistry.NOOP,
                new StandardEnvironment(),
                List.of(),
                null,
                null);
    }

    public A2UiFactsHop(
            ChatModel chatModel,
            A2UiHostToolCatalog toolCatalog,
            int maxToolRounds,
            List<Advisor> factsHopAdvisors,
            ObservationRegistry observationRegistry,
            Environment environment,
            List<ToolCallConfirmationPolicy> confirmationPolicies,
            ToolExecutionEligibilityChecker eligibilityChecker,
            ToolExecutionExceptionProcessor exceptionProcessor) {
        this.chatModel = chatModel;
        this.toolCatalog = toolCatalog;
        this.maxToolRounds = Math.max(1, maxToolRounds);
        this.factsHopAdvisors = factsHopAdvisors == null ? List.of() : List.copyOf(factsHopAdvisors);
        this.observationRegistry = observationRegistry == null ? ObservationRegistry.NOOP : observationRegistry;
        this.environment = environment == null ? new StandardEnvironment() : environment;
        this.confirmationPolicies = confirmationPolicies == null ? List.of() : List.copyOf(confirmationPolicies);
        this.eligibilityChecker = eligibilityChecker;
        this.exceptionProcessor = exceptionProcessor;
    }

    public A2UiSurfaceRequest enrich(
            A2UiSurfaceRequest request,
            String requestId,
            boolean lifecycleEvents,
            Consumer<A2UiRuntimeEvent> progress) {
        List<ToolCallback> hostTools = toolCatalog.hostTools();
        if (hostTools.isEmpty()) {
            return request;
        }
        List<String> toolResults = new ArrayList<>();
        AtomicInteger rounds = new AtomicInteger();
        List<ToolCallback> bounded = new ArrayList<>();
        for (ToolCallback tool : hostTools) {
            bounded.add(new BoundedProgressToolCallback(
                    tool, rounds, maxToolRounds, toolResults, requestId, lifecycleEvents, progress));
        }
        String summary;
        try {
            ChatClient client = factsHopClient(bounded);
            summary = client.prompt()
                    .system("""
                            You gather world facts for a UI compose step.
                            Call the host tools you need. Do not invent values the tools can return.
                            Do not emit A2UI JSON, tool schemas, or UI layout.
                            After the tools return, reply with a short factual summary only.
                            """)
                    .user(userPrompt(request))
                    .tools(bounded.toArray())
                    .call()
                    .content();
        } catch (RuntimeException ex) {
            throw wrapFailure(ex, "Host tool facts hop failed: ");
        }
        String facts = formatFacts(toolResults, summary);
        if (facts.isBlank()) {
            return request;
        }
        return withInstructions(request, facts);
    }

    private ChatClient factsHopClient(List<ToolCallback> allowedTools) {
        ChatClient.Builder builder = ChatClient.builder(
                chatModel,
                observationRegistry,
                null,
                null,
                A2UiFactsHopToolCalling.advisorBuilder(
                        allowedTools,
                        observationRegistry,
                        environment,
                        confirmationPolicies,
                        eligibilityChecker,
                        exceptionProcessor));
        if (!factsHopAdvisors.isEmpty()) {
            builder.defaultAdvisors(factsHopAdvisors);
        }
        return builder.build();
    }

    static String userPrompt(A2UiSurfaceRequest request) {
        StringBuilder prompt = new StringBuilder();
        prompt.append(request.content() == null ? "" : request.content());
        if (request.context() != null && request.context().instructions() != null
                && !request.context().instructions().isBlank()) {
            prompt.append("\n\nContext: ").append(request.context().instructions());
        }
        return prompt.toString();
    }

    static String formatFacts(List<String> toolResults, String summary) {
        StringBuilder facts = new StringBuilder();
        if (toolResults != null && !toolResults.isEmpty()) {
            facts.append(FACTS_HEADER);
            for (String result : toolResults) {
                facts.append('\n').append(result);
            }
        }
        if (summary != null && !summary.isBlank()) {
            if (!facts.isEmpty()) {
                facts.append('\n');
            } else {
                facts.append(FACTS_HEADER).append('\n');
            }
            facts.append(summary.trim());
        }
        return facts.toString().trim();
    }

    static RuntimeException wrapFailure(RuntimeException ex, String prefix) {
        SurfaceExecutionException surface = findSurfaceFailure(ex);
        if (surface != null) {
            return surface;
        }
        return new SurfaceExecutionException(
                prefix + ex.getMessage(),
                A2UiErrorCode.TRANSFORM_FAILED.code(),
                null);
    }

    static SurfaceExecutionException findSurfaceFailure(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof SurfaceExecutionException surface) {
                return surface;
            }
            current = current.getCause();
        }
        return null;
    }

    @SuppressWarnings("deprecation")
    static A2UiSurfaceRequest withInstructions(A2UiSurfaceRequest request, String facts) {
        A2UiSurfaceRequest.Context existing = request.context();
        String instructions = facts;
        if (existing != null && existing.instructions() != null && !existing.instructions().isBlank()) {
            instructions = existing.instructions().trim() + "\n" + facts;
        }
        A2UiSurfaceRequest.Context context = new A2UiSurfaceRequest.Context(
                existing == null ? null : existing.intent(),
                existing == null ? null : existing.preferredComponents(),
                instructions);
        return new A2UiSurfaceRequest(
                request.content(),
                context,
                request.a2uiClientCapabilities(),
                request.metadata());
    }

    private static final class BoundedProgressToolCallback implements ToolCallback {

        private final ToolCallback delegate;
        private final AtomicInteger rounds;
        private final int maxToolRounds;
        private final List<String> toolResults;
        private final String requestId;
        private final boolean lifecycleEvents;
        private final Consumer<A2UiRuntimeEvent> progress;

        private BoundedProgressToolCallback(
                ToolCallback delegate,
                AtomicInteger rounds,
                int maxToolRounds,
                List<String> toolResults,
                String requestId,
                boolean lifecycleEvents,
                Consumer<A2UiRuntimeEvent> progress) {
            this.delegate = delegate;
            this.rounds = rounds;
            this.maxToolRounds = maxToolRounds;
            this.toolResults = toolResults;
            this.requestId = requestId;
            this.lifecycleEvents = lifecycleEvents;
            this.progress = progress;
        }

        @Override
        public ToolDefinition getToolDefinition() {
            return delegate.getToolDefinition();
        }

        @Override
        public ToolMetadata getToolMetadata() {
            return delegate.getToolMetadata();
        }

        @Override
        public String call(String toolInput) {
            return call(toolInput, null);
        }

        @Override
        public String call(String toolInput, ToolContext toolContext) {
            int round = rounds.incrementAndGet();
            if (round > maxToolRounds) {
                throw new SurfaceExecutionException(
                        "Host tool facts hop exceeded max tool rounds (" + maxToolRounds + ")",
                        A2UiErrorCode.TRANSFORM_FAILED.code(),
                        null);
            }
            String toolName = delegate.getToolDefinition().name();
            emit(A2UiRuntimeEvent.ToolProgress.PHASE_START, toolName);
            try {
                String result = toolContext == null
                        ? delegate.call(toolInput)
                        : delegate.call(toolInput, toolContext);
                toolResults.add(toolName + ": " + (result == null ? "" : result));
                return result;
            } catch (RuntimeException ex) {
                throw wrapFailure(ex, "Host tool " + toolName + " failed: ");
            } finally {
                emit(A2UiRuntimeEvent.ToolProgress.PHASE_END, toolName);
            }
        }

        private void emit(String phase, String toolName) {
            if (!lifecycleEvents || progress == null) {
                return;
            }
            progress.accept(new A2UiRuntimeEvent.ToolProgress(requestId, toolName, phase));
        }
    }
}
